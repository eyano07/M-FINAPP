package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.NoteFrais;
import com.mbsc.finapp.domain.ParametresEntreprise;
import com.mbsc.finapp.domain.ParametresPaie;
import com.mbsc.finapp.domain.enums.CategorieNote;
import com.mbsc.finapp.domain.enums.ModuleMetier;
import com.mbsc.finapp.domain.enums.OrganismePaie;
import com.mbsc.finapp.domain.enums.StatutBulletin;
import com.mbsc.finapp.domain.enums.StatutNote;
import com.mbsc.finapp.dto.drh.NotesPaieResponse;
import com.mbsc.finapp.dto.drh.NotesPaieResponse.NoteResume;
import com.mbsc.finapp.dto.drh.NotesPaieResponse.VersementFiscal;
import com.mbsc.finapp.dto.notes.LigneNoteFraisRequest;
import com.mbsc.finapp.exception.TransitionInvalideException;
import com.mbsc.finapp.repository.BulletinPaieRepository;
import com.mbsc.finapp.repository.NoteFraisRepository;
import com.mbsc.finapp.repository.ParametresEntrepriseRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Panneaux du tableau de bord « cotisations à payer à l'État » (18/12/2026) : IPR (DGI), INSS (CNSS), INPP et ONEM.
 *
 * <p><b>Mode calculé</b> (par défaut) : rien n'est recalculé ici ; chaque mois de paie est lu par
 * {@link PaieNoteService#etatInterne}, l'état que le DRH voit dans « Règlement de la paie » (montant dû à chaque
 * organisme depuis les bulletins VALIDÉS, et sa note de versement). Un mois comptabilisé avant la mise en place des
 * notes de paie (aucune note de paie, aucun bulletin éligible) a été réglé hors de l'application : pas une dette.</p>
 *
 * <p><b>Mode « Fiscalité fixe »</b> : l'administrateur fixe un montant mensuel par institution, dû chaque mois à partir
 * du mois choisi, sans paie dans l'application. Chaque mois se règle par une note de versement par institution
 * ({@link #creerNoteFixe}), qui suit le circuit des notes (DFIN, DA, caisse). Les bulletins de paie, s'il y en a, restent
 * calculés selon le code du travail : seul le montant versé à l'État devient le montant fixe.</p>
 *
 * <p>Dans les deux modes, un mois est réglé quand sa note de versement est PAYÉE ; il est en retard s'il ne l'est pas
 * après l'échéance légale, le {@value #JOUR_ECHEANCE} du mois qui suit (IPR, CNSS et INPP : déclaration et paiement au
 * plus tard le 15 du mois suivant). L'administrateur affiche ou masque chaque panneau ({@link #definirVisibilite}).</p>
 */
@Service
@RequiredArgsConstructor
public class CotisationsEtatService {

    private static final Logger log = LoggerFactory.getLogger(CotisationsEtatService.class);

    /** Échéance de déclaration et de paiement : le 15 du mois qui suit la paie. */
    public static final int JOUR_ECHEANCE = 15;

    /** Au plus dix ans de mois dus en mode fixe (garde-fou contre un mois de départ saisi par erreur). */
    static final int MOIS_MAX = 120;

    /** Les institutions des panneaux, dans l'ordre d'affichage (ONEM ajouté le 18/12/2026). */
    static final List<OrganismePaie> ORGANISMES = List.of(OrganismePaie.IPR, OrganismePaie.CNSS, OrganismePaie.INPP,
        OrganismePaie.ONEM);

    private final BulletinPaieRepository bulletins;
    private final PaieNoteService paieNotes;
    private final NoteFraisRepository noteRepository;
    private final NoteFraisService noteFraisService;
    private final ParametresEntrepriseRepository parametresRepository;
    private final ParametresEntrepriseService parametresEntreprise;
    private final ParametresPaieService parametresPaie;
    private final ModuleConfigService modules;

    /** PAYE : note de versement payée ; EN_PAIEMENT : note créée, dans le circuit ; A_PAYER : aucune note ; NEANT : rien de dû. */
    public enum StatutPeriode { PAYE, EN_PAIEMENT, A_PAYER, NEANT }

    /** Un mois pour une institution : dû, reste à payer, échéance, et sa note de versement si elle existe. */
    public record Periode(int mois, int annee, BigDecimal montant, BigDecimal reste, StatutPeriode statut,
                          LocalDate echeance, boolean enRetard, Long noteId, String noteReference) { }

    /**
     * Un panneau : reste à payer tous mois confondus, dont la part en retard (dette échue), le dernier mois et la liste
     * des mois non réglés. {@code montantFixe} : vrai en mode « Fiscalité fixe », {@code montantMensuel} étant alors le
     * montant fixé par l'administrateur.
     */
    public record Panneau(String code, String titre, String organisme, BigDecimal resteAPayer,
                          BigDecimal montantEnRetard, int moisEnRetard, Periode dernierePeriode,
                          List<Periode> impayes, boolean montantFixe, BigDecimal montantMensuel) { }

    /** {@code onem} : null (ancien écran) = inchangé. */
    public record Visibilite(boolean ipr, boolean inss, boolean inpp, Boolean onem) {
        public Visibilite(boolean ipr, boolean inss, boolean inpp) {
            this(ipr, inss, inpp, null);
        }

        boolean onemVisible() {
            return onem == null || onem;
        }
    }

    /** Réglage vu par l'administrateur : panneaux affichés, et si le module Paie actif permet de les montrer. */
    public record VisibiliteResponse(boolean ipr, boolean inss, boolean inpp, boolean onem, boolean modulePaieActif) { }

    /** Mode « Fiscalité fixe » : actif, mois de départ, montants mensuels (USD) par institution. */
    public record FiscaliteFixe(boolean actif, Integer debutMois, Integer debutAnnee,
                                BigDecimal ipr, BigDecimal inss, BigDecimal inpp, BigDecimal onem) {
        public FiscaliteFixe(boolean actif, Integer debutMois, Integer debutAnnee, BigDecimal ipr, BigDecimal inss, BigDecimal inpp) {
            this(actif, debutMois, debutAnnee, ipr, inss, inpp, null);
        }
    }

    // ---------------------------------------------------------------------
    // Panneaux
    // ---------------------------------------------------------------------

    /**
     * Panneaux visibles, dans l'ordre IPR, INSS, INPP, ONEM. Mode calculé : liste vide si le module Paie est désactivé.
     * Mode fixe : affichés même sans le module Paie (les montants ne viennent pas des bulletins).
     */
    @PreAuthorize("hasAnyRole('DFIN', 'DA', 'COMPTABLE', 'ADMIN', 'DG', 'RESP_DRH')")
    @Transactional(readOnly = true)
    public List<Panneau> panneaux() {
        return panneauxInterne();
    }

    private List<Panneau> panneauxInterne() {
        ParametresEntreprise p = parametres();
        Visibilite v = visibilite(p);
        if (!(v.ipr() || v.inss() || v.inpp() || v.onemVisible())) {
            return List.of();
        }
        LocalDate aujourdhui = LocalDate.now();
        List<Panneau> panneaux = new ArrayList<>();
        if (p != null && p.isFiscaliteFixe()) {
            Map<YearMonth, List<NoteFrais>> notes = new LinkedHashMap<>();
            for (YearMonth ym : moisDus(p.getFiscaliteFixeDebut(), aujourdhui)) {
                notes.put(ym, noteRepository.findNotesPaie(ym.getMonthValue(), ym.getYear()));
            }
            for (OrganismePaie o : visibles(v)) {
                panneaux.add(calculerFixe(o, titre(o), montantFixe(p, o), notes, aujourdhui));
            }
            return panneaux;
        }
        if (!modules.estActif(ModuleMetier.DRH_PAIE)) {
            return List.of();
        }
        List<NotesPaieResponse> etats = bulletins.findPeriodesAvecStatut(StatutBulletin.VALIDE).stream()
            .map(r -> paieNotes.etatInterne(((Number) r[1]).intValue(), ((Number) r[0]).intValue()))
            .toList();
        for (OrganismePaie o : visibles(v)) {
            panneaux.add(calculer(o, titre(o), etats, aujourdhui));
        }
        return panneaux;
    }

    /**
     * Mode fixe : crée et soumet au DFIN la note de versement d'un mois pour une institution, au montant fixé par
     * l'administrateur. Une note par institution et par mois ; elle suit le circuit des notes (DFIN, DA, caisse) et son
     * paiement règle le mois. Comptes débités : ceux de la dette de l'institution, comme les notes de versement de la paie
     * (IPR 4472, INPP 44282, ONEM 44281 ; CNSS réparti entre 4311, 4312 et 4313 au prorata des taux des paramètres de paie).
     */
    @PreAuthorize("hasAnyRole('COMPTABLE', 'RESP_DRH', 'ADMIN')")
    @Transactional
    public List<Panneau> creerNoteFixe(OrganismePaie organisme, int mois, int annee) {
        ParametresEntreprise p = parametres();
        if (p == null || !p.isFiscaliteFixe()) {
            throw new TransitionInvalideException("Le mode Fiscalité fixe n'est pas activé : les notes de versement se "
                + "créent depuis le règlement de la paie (DRH › Bulletins de paie).");
        }
        if (!ORGANISMES.contains(organisme)) {
            throw new TransitionInvalideException("Le mode Fiscalité fixe ne couvre que l'IPR, l'INSS, l'INPP et l'ONEM.");
        }
        if (mois < 1 || mois > 12) {
            throw new TransitionInvalideException("Mois invalide : " + mois + ".");
        }
        if (!moisDus(p.getFiscaliteFixeDebut(), LocalDate.now()).contains(YearMonth.of(annee, mois))) {
            throw new TransitionInvalideException("Le mois " + periode(mois, annee) + " n'est pas dû : la fiscalité "
                + "fixe court du " + periode(p.getFiscaliteFixeDebut()) + " au mois en cours.");
        }
        BigDecimal montant = montantFixe(p, organisme);
        if (montant.signum() <= 0) {
            throw new TransitionInvalideException("Aucun montant fixe n'est défini pour " + titre(organisme)
                + " : l'administrateur le saisit dans Paramètres › Fiscalité fixe.");
        }
        boolean existe = noteRepository.findNotesPaie(mois, annee).stream()
            .anyMatch(n -> n.getCategorie() == CategorieNote.IMPOT_PAIE && n.getOrganismePaie() == organisme
                && n.getStatut() != StatutNote.ANNULEE);
        if (existe) {
            throw new TransitionInvalideException("Une note " + titre(organisme) + " existe déjà pour "
                + periode(mois, annee) + " : annulez-la d'abord pour en créer une nouvelle.");
        }
        Map<String, BigDecimal> ventilation = ventilationFixe(organisme, montant, parametresPaie.get());
        List<LigneNoteFraisRequest> lignes = ventilation.entrySet().stream()
            .map(e -> new LigneNoteFraisRequest(e.getValue(), e.getKey(),
                organisme.libelle() + " " + periode(mois, annee) + " — montant fixe"
                    + (ventilation.size() > 1 ? " (compte " + e.getKey() + ")" : ""),
                false, null, null, null, null, false, null, null, null))
            .toList();
        NoteFrais note = noteFraisService.creerEtSoumettreNotePaieInterne(CategorieNote.IMPOT_PAIE, mois, annee, organisme,
            organisme.libelle() + " — " + periode(mois, annee) + " (fiscalité fixe)",
            organisme.beneficiaire(),
            "Versement mensuel au montant fixé par l'administrateur (mode Fiscalité fixe) : " + montant + " USD. "
                + "Débite " + (ventilation.size() > 1 ? "les comptes " : "le compte ") + String.join(", ", ventilation.keySet())
                + " de la dette envers l'institution.",
            lignes);
        log.info("Fiscalité fixe : note {} créée pour {} {} ({} USD)", note.getReference(), organisme,
            periode(mois, annee), montant);
        return panneauxInterne();
    }

    /**
     * Refuse de créer depuis l'écran de paie la note d'une institution couverte par la fiscalité fixe : son montant
     * serait celui des bulletins, pas le montant fixé par l'administrateur.
     */
    @Transactional(readOnly = true)
    public void exigerModeCalcule(OrganismePaie organisme) {
        ParametresEntreprise p = parametres();
        if (p != null && p.isFiscaliteFixe() && ORGANISMES.contains(organisme)) {
            throw new TransitionInvalideException("Mode Fiscalité fixe activé : la note " + titre(organisme)
                + " se crée depuis le tableau de bord (panneau « À payer à l'État »), au montant fixé par l'administrateur.");
        }
    }

    // ---------------------------------------------------------------------
    // Réglages de l'administrateur
    // ---------------------------------------------------------------------

    /** Panneaux affichés ou masqués (page d'administration). */
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public VisibiliteResponse visibilite() {
        Visibilite v = visibilite(parametres());
        return new VisibiliteResponse(v.ipr(), v.inss(), v.inpp(), v.onemVisible(), modules.estActif(ModuleMetier.DRH_PAIE));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public VisibiliteResponse definirVisibilite(Visibilite v) {
        ParametresEntreprise p = parametresEntreprise.obtenirEntite();
        p.setPanneauIprVisible(v.ipr());
        p.setPanneauInssVisible(v.inss());
        p.setPanneauInppVisible(v.inpp());
        if (v.onem() != null) p.setPanneauOnemVisible(v.onem());
        parametresRepository.save(p);
        log.info("Panneaux des cotisations à l'État : IPR {}, INSS {}, INPP {}, ONEM {}",
            v.ipr() ? "affiché" : "masqué", v.inss() ? "affiché" : "masqué", v.inpp() ? "affiché" : "masqué",
            p.isPanneauOnemVisible() ? "affiché" : "masqué");
        return new VisibiliteResponse(v.ipr(), v.inss(), v.inpp(), p.isPanneauOnemVisible(), modules.estActif(ModuleMetier.DRH_PAIE));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public FiscaliteFixe fiscaliteFixe() {
        return lireFiscaliteFixe(parametres());
    }

    /**
     * Active ou désactive la fiscalité fixe et enregistre les montants. Un changement de montant vaut pour les mois qui
     * n'ont pas encore de note de versement ; une note déjà créée garde son montant.
     */
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public FiscaliteFixe definirFiscaliteFixe(FiscaliteFixe f) {
        BigDecimal ipr = montantSaisi(f.ipr(), "IPR");
        BigDecimal inss = montantSaisi(f.inss(), "INSS");
        BigDecimal inpp = montantSaisi(f.inpp(), "INPP");
        ParametresEntreprise avant = parametres();
        // Ancien écran sans le champ ONEM : le montant ONEM enregistré est gardé.
        BigDecimal onem = f.onem() != null ? montantSaisi(f.onem(), "ONEM")
            : avant == null ? BigDecimal.ZERO.setScale(2) : nz(avant.getMontantFixeOnem());
        LocalDate debut = null;
        if (f.debutMois() != null || f.debutAnnee() != null) {
            if (f.debutMois() == null || f.debutAnnee() == null || f.debutMois() < 1 || f.debutMois() > 12
                    || f.debutAnnee() < 2000 || f.debutAnnee() > 2100) {
                throw new TransitionInvalideException("Mois de départ invalide : choisissez un mois et une année.");
            }
            debut = LocalDate.of(f.debutAnnee(), f.debutMois(), 1);
        }
        if (f.actif()) {
            if (debut == null) {
                throw new TransitionInvalideException("Choisissez le mois à partir duquel les montants fixes sont dus.");
            }
            if (YearMonth.from(debut).isBefore(YearMonth.now().minusMonths(MOIS_MAX - 1L))) {
                throw new TransitionInvalideException("Le mois de départ ne peut pas remonter à plus de "
                    + MOIS_MAX / 12 + " ans.");
            }
            if (ipr.add(inss).add(inpp).add(onem).signum() <= 0) {
                throw new TransitionInvalideException("Saisissez au moins un montant mensuel (IPR, INSS, INPP ou ONEM).");
            }
        }
        ParametresEntreprise p = parametresEntreprise.obtenirEntite();
        p.setFiscaliteFixe(f.actif());
        p.setFiscaliteFixeDebut(debut);
        p.setMontantFixeIpr(ipr);
        p.setMontantFixeInss(inss);
        p.setMontantFixeInpp(inpp);
        p.setMontantFixeOnem(onem);
        parametresRepository.save(p);
        log.info("Fiscalité fixe {} : à partir de {}, IPR {} USD, INSS {} USD, INPP {} USD, ONEM {} USD",
            f.actif() ? "activée" : "désactivée", debut, ipr, inss, inpp, onem);
        return lireFiscaliteFixe(p);
    }

    // ---------------------------------------------------------------------
    // Calculs (fonctions pures, testées seules)
    // ---------------------------------------------------------------------

    /** Panneau d'une institution à partir des états mensuels de la paie (mode calculé). */
    static Panneau calculer(OrganismePaie organisme, String titre, List<NotesPaieResponse> etats, LocalDate aujourdhui) {
        List<Periode> periodes = new ArrayList<>();
        for (NotesPaieResponse e : etats) {
            if (e.bulletinsValides() == 0) continue;
            // Mois comptabilisé avant les notes de paie : réglé hors de l'application, pas une dette.
            if (e.notePaie() == null && e.bulletinsEligibles() == 0) continue;
            VersementFiscal vf = e.versements().stream().filter(x -> x.organisme() == organisme).findFirst().orElse(null);
            if (vf == null) continue;
            periodes.add(periode(e.mois(), e.annee(), nz(vf.montant()), vf.note(), aujourdhui));
        }
        return assembler(organisme, titre, periodes, false, null);
    }

    /** Panneau d'une institution en mode « Fiscalité fixe » : chaque mois dû vaut le montant fixe, sauf note déjà créée. */
    static Panneau calculerFixe(OrganismePaie organisme, String titre, BigDecimal montantFixe,
                                Map<YearMonth, List<NoteFrais>> notesParMois, LocalDate aujourdhui) {
        List<Periode> periodes = new ArrayList<>();
        notesParMois.forEach((ym, notes) -> {
            NoteResume note = notes.stream()
                .filter(n -> n.getCategorie() == CategorieNote.IMPOT_PAIE && n.getOrganismePaie() == organisme
                    && n.getStatut() != StatutNote.ANNULEE)
                .findFirst().map(NoteResume::from).orElse(null);
            periodes.add(periode(ym.getMonthValue(), ym.getYear(), nz(montantFixe), note, aujourdhui));
        });
        return assembler(organisme, titre, periodes, true, nz(montantFixe));
    }

    /** Un mois : le montant de sa note s'il en a une, sinon le montant dû ; payé quand la note est PAYÉE. */
    private static Periode periode(int mois, int annee, BigDecimal du, NoteResume note, LocalDate aujourdhui) {
        BigDecimal montant = note != null && note.montant() != null ? note.montant() : du;
        StatutPeriode statut;
        BigDecimal reste;
        if (montant.signum() <= 0) {
            statut = StatutPeriode.NEANT;
            reste = BigDecimal.ZERO;
        } else if (note != null && note.statut() == StatutNote.PAYEE) {
            statut = StatutPeriode.PAYE;
            reste = BigDecimal.ZERO;
        } else {
            statut = note != null ? StatutPeriode.EN_PAIEMENT : StatutPeriode.A_PAYER;
            reste = montant;
        }
        LocalDate echeance = echeance(mois, annee);
        return new Periode(mois, annee, montant, reste, statut, echeance,
            reste.signum() > 0 && aujourdhui.isAfter(echeance),
            note == null ? null : note.id(), note == null ? null : note.reference());
    }

    private static Panneau assembler(OrganismePaie organisme, String titre, List<Periode> periodes,
                                     boolean fixe, BigDecimal montantMensuel) {
        periodes.sort(Comparator.comparingInt(Periode::annee).thenComparingInt(Periode::mois));
        List<Periode> impayes = periodes.stream().filter(p -> p.reste().signum() > 0).toList();
        BigDecimal resteAPayer = impayes.stream().map(Periode::reste).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<Periode> enRetard = impayes.stream().filter(Periode::enRetard).toList();
        BigDecimal montantEnRetard = enRetard.stream().map(Periode::reste).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Panneau(organisme.name(), titre, organisme.beneficiaire(), resteAPayer, montantEnRetard,
            enRetard.size(), periodes.isEmpty() ? null : periodes.get(periodes.size() - 1), impayes, fixe, montantMensuel);
    }

    /** Mois dus en mode fixe : du mois de départ au mois en cours inclus (aucun si le départ est à venir). */
    static List<YearMonth> moisDus(LocalDate debut, LocalDate aujourdhui) {
        List<YearMonth> mois = new ArrayList<>();
        if (debut == null) return mois;
        YearMonth fin = YearMonth.from(aujourdhui);
        YearMonth m = YearMonth.from(debut);
        if (m.isBefore(fin.minusMonths(MOIS_MAX - 1L))) m = fin.minusMonths(MOIS_MAX - 1L);
        for (; !m.isAfter(fin); m = m.plusMonths(1)) mois.add(m);
        return mois;
    }

    /**
     * Comptes débités par la note fixe d'une institution. CNSS : réparti entre prestations familiales (4311), risques
     * professionnels (4312) et retraite (4313, parts salariale et patronale) au prorata des taux des paramètres de paie,
     * le reste de l'arrondi allant à la retraite.
     */
    static Map<String, BigDecimal> ventilationFixe(OrganismePaie organisme, BigDecimal montant, ParametresPaie taux) {
        Map<String, BigDecimal> v = new LinkedHashMap<>();
        if (organisme != OrganismePaie.CNSS) {
            v.put(organisme.comptes().get(0), montant);
            return v;
        }
        BigDecimal pf = nz(taux.getTauxCnssPf());
        BigDecimal rp = nz(taux.getTauxCnssRp());
        BigDecimal retraite = nz(taux.getTauxCnssOuvriere()).add(nz(taux.getTauxCnssPensionPatronale()));
        BigDecimal total = pf.add(rp).add(retraite);
        if (total.signum() <= 0) {
            v.put(PaieComptabilisationService.COMPTE_CNSS_RETRAITE, montant);
            return v;
        }
        BigDecimal mPf = montant.multiply(pf).divide(total, 2, RoundingMode.HALF_UP);
        BigDecimal mRp = montant.multiply(rp).divide(total, 2, RoundingMode.HALF_UP);
        BigDecimal mRetraite = montant.subtract(mPf).subtract(mRp);
        if (mPf.signum() > 0) v.put(PaieComptabilisationService.COMPTE_CNSS_PF, mPf);
        if (mRp.signum() > 0) v.put(PaieComptabilisationService.COMPTE_CNSS_RP, mRp);
        if (mRetraite.signum() > 0) v.put(PaieComptabilisationService.COMPTE_CNSS_RETRAITE, mRetraite);
        return v;
    }

    /** Le {@value #JOUR_ECHEANCE} du mois qui suit la paie. */
    static LocalDate echeance(int mois, int annee) {
        return LocalDate.of(annee, mois, 1).plusMonths(1).withDayOfMonth(JOUR_ECHEANCE);
    }

    // ---------------------------------------------------------------------
    // Outils
    // ---------------------------------------------------------------------

    private ParametresEntreprise parametres() {
        return parametresRepository.findAll().stream().findFirst().orElse(null);
    }

    private static FiscaliteFixe lireFiscaliteFixe(ParametresEntreprise p) {
        if (p == null) {
            return new FiscaliteFixe(false, null, null, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        }
        LocalDate d = p.getFiscaliteFixeDebut();
        return new FiscaliteFixe(p.isFiscaliteFixe(), d == null ? null : d.getMonthValue(), d == null ? null : d.getYear(),
            nz(p.getMontantFixeIpr()), nz(p.getMontantFixeInss()), nz(p.getMontantFixeInpp()), nz(p.getMontantFixeOnem()));
    }

    private static Visibilite visibilite(ParametresEntreprise p) {
        return p == null ? new Visibilite(true, true, true, true)
            : new Visibilite(p.isPanneauIprVisible(), p.isPanneauInssVisible(), p.isPanneauInppVisible(), p.isPanneauOnemVisible());
    }

    private static List<OrganismePaie> visibles(Visibilite v) {
        List<OrganismePaie> l = new ArrayList<>();
        if (v.ipr()) l.add(OrganismePaie.IPR);
        if (v.inss()) l.add(OrganismePaie.CNSS);
        if (v.inpp()) l.add(OrganismePaie.INPP);
        if (v.onemVisible()) l.add(OrganismePaie.ONEM);
        return l;
    }

    private static BigDecimal montantFixe(ParametresEntreprise p, OrganismePaie o) {
        return nz(switch (o) {
            case IPR -> p.getMontantFixeIpr();
            case CNSS -> p.getMontantFixeInss();
            case INPP -> p.getMontantFixeInpp();
            case ONEM -> p.getMontantFixeOnem();
            default -> BigDecimal.ZERO;
        });
    }

    private static BigDecimal montantSaisi(BigDecimal m, String nom) {
        if (m == null) return BigDecimal.ZERO.setScale(2);
        if (m.signum() < 0) {
            throw new TransitionInvalideException("Le montant mensuel " + nom + " ne peut pas être négatif.");
        }
        return m.setScale(2, RoundingMode.HALF_UP);
    }

    static String titre(OrganismePaie o) {
        return o == OrganismePaie.CNSS ? "INSS (CNSS)" : o.name();
    }

    private static String periode(int mois, int annee) {
        return String.format("%02d/%d", mois, annee);
    }

    private static String periode(LocalDate d) {
        return d == null ? "?" : periode(d.getMonthValue(), d.getYear());
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
