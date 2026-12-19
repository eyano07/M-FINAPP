package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.CompteOHADA;
import com.mbsc.finapp.domain.Employe;
import com.mbsc.finapp.dto.drh.EmployeRequest;
import com.mbsc.finapp.dto.drh.EmployeResponse;
import com.mbsc.finapp.exception.RessourceIntrouvableException;
import com.mbsc.finapp.exception.TransitionInvalideException;
import com.mbsc.finapp.repository.CompteOHADARepository;
import com.mbsc.finapp.repository.EmployeRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.List;

/**
 * Personnel MBSC (module DRH_PERSONNEL). Le matricule (format hérité
 * "MBSC-NNN", conservé pour continuité avec les dossiers physiques déjà en
 * circulation) est toujours généré côté serveur, jamais saisi.
 *
 * <p>Un employé n'est jamais supprimé : {@link #desactiver} bascule
 * {@code actif=false}, seul moyen de le retirer des listes courantes sans
 * casser l'historique (bulletins, présences, missions) qui le référence.</p>
 *
 * <p>Audit DRH du 15/11/2026 : chaque agent reçoit à sa création son propre compte de rémunérations dues sous
 * 42211 (D-02) et son compte d'avances sous 4211 (D-06) ; son compte de prêt (272…) se choisit sur la fiche (D-03).
 * Voir {@code PaieComptabilisationService} et {@code AvanceSalaireService}.</p>
 */
@Service
@RequiredArgsConstructor
public class EmployeService {

    private static final Logger log = LoggerFactory.getLogger(EmployeService.class);

    private final EmployeRepository repository;
    private final CompteOHADARepository compteRepository;
    private final LienUtilisateurAgentService lienUtilisateur;
    private final ParametresEntrepriseService parametres;

    @PreAuthorize("hasAnyRole('RESP_DRH', 'ADMIN')")
    @Transactional(readOnly = true)
    public List<EmployeResponse> lister() {
        return repository.findByActifTrueOrderByNomComplet().stream().map(EmployeResponse::from).toList();
    }

    @PreAuthorize("hasAnyRole('RESP_DRH', 'ADMIN')")
    @Transactional(readOnly = true)
    public List<EmployeResponse> rechercher(String recherche) {
        if (!StringUtils.hasText(recherche)) {
            return lister();
        }
        return repository.rechercher(recherche.trim()).stream().map(EmployeResponse::from).toList();
    }

    @PreAuthorize("hasAnyRole('RESP_DRH', 'ADMIN')")
    @Transactional(readOnly = true)
    public EmployeResponse consulter(Long id) {
        return EmployeResponse.from(charger(id));
    }

    @PreAuthorize("hasAnyRole('RESP_DRH', 'ADMIN')")
    @Transactional
    public EmployeResponse creer(EmployeRequest req) {
        Employe e = Employe.builder()
            .matricule(genererMatricule())
            .build();
        appliquer(e, req);
        e.setCompteRemuneration(ouvrirCompte(e.getNomComplet()).getNumero());
        e.setCompteAvance(ouvrirCompteAvance(e.getNomComplet()).getNumero());
        e.setComptePret(ouvrirComptePret(e.getNomComplet()).getNumero());
        e = repository.save(e);
        log.info("Employé créé [matricule={}, nom={}, compte={}, avances={}, prêts={}]", e.getMatricule(),
            e.getNomComplet(), e.getCompteRemuneration(), e.getCompteAvance(), e.getComptePret());
        return EmployeResponse.from(e);
    }

    @PreAuthorize("hasAnyRole('RESP_DRH', 'ADMIN')")
    @Transactional
    public EmployeResponse modifier(Long id, EmployeRequest req) {
        Employe e = charger(id);
        appliquer(e, req);
        // Le compte ne change pas ; son intitulé suit le nom de l'agent. Une fiche sans compte en reçoit un.
        if (e.getCompteRemuneration() == null) {
            e.setCompteRemuneration(ouvrirCompte(e.getNomComplet()).getNumero());
        } else {
            compteRepository.findByNumero(e.getCompteRemuneration())
                .filter(c -> c.getParent() != null && COMPTE_REMUNERATIONS.equals(c.getParent().getNumero()))
                .ifPresent(c -> c.setLibelle(libelleCompte(e.getNomComplet())));
        }
        // Même règle pour le compte d'avances (audit DRH du 15/11/2026, D-06).
        if (e.getCompteAvance() == null) {
            e.setCompteAvance(ouvrirCompteAvance(e.getNomComplet()).getNumero());
        } else {
            compteRepository.findByNumero(e.getCompteAvance())
                .filter(c -> c.getParent() != null && COMPTE_AVANCES.equals(c.getParent().getNumero()))
                .ifPresent(c -> c.setLibelle(libelleCompteAvance(e.getNomComplet())));
        }
        // Même règle pour le compte de prêt (ouvert automatiquement depuis le 18/12/2026).
        if (e.getComptePret() == null) {
            e.setComptePret(ouvrirComptePret(e.getNomComplet()).getNumero());
        } else {
            compteRepository.findByNumero(e.getComptePret())
                .filter(c -> c.getParent() != null && COMPTE_PRETS.equals(c.getParent().getNumero()))
                .ifPresent(c -> c.setLibelle(libelleComptePret(e.getNomComplet())));
        }
        log.info("Employé modifié [matricule={}]", e.getMatricule());
        return EmployeResponse.from(e);
    }

    @PreAuthorize("hasAnyRole('RESP_DRH', 'ADMIN')")
    @Transactional
    public EmployeResponse desactiver(Long id) {
        Employe e = charger(id);
        e.setActif(false);
        log.info("Employé désactivé [matricule={}]", e.getMatricule());
        return EmployeResponse.from(e);
    }

    @PreAuthorize("hasAnyRole('RESP_DRH', 'ADMIN')")
    @Transactional
    public EmployeResponse reactiver(Long id) {
        Employe e = charger(id);
        e.setActif(true);
        log.info("Employé réactivé [matricule={}]", e.getMatricule());
        return EmployeResponse.from(e);
    }

    private Employe charger(Long id) {
        return repository.findById(id)
            .orElseThrow(() -> RessourceIntrouvableException.of("Employe", id));
    }

    private void appliquer(Employe e, EmployeRequest req) {
        lienUtilisateur.lierDepuisAgent(e, req.utilisateurId());
        e.setNomComplet(req.nomComplet());
        e.setCategorie(req.categorie());
        e.setPoste(req.poste());
        e.setAffectation(req.affectation());
        e.setEmail(req.email());
        e.setTelephone(req.telephone());
        e.setDateEmbauche(req.dateEmbauche());
        e.setDateNaissance(req.dateNaissance());
        e.setSalaireBaseUsd(req.salaireBaseUsd());
        e.setSituationFamiliale(req.situationFamiliale());
        e.setNombreEnfants(req.nombreEnfants() != null ? req.nombreEnfants() : 0);
        e.setDiplome(req.diplome());
        e.setAncienneteAnnees(req.ancienneteAnnees() != null ? req.ancienneteAnnees() : 0);
        e.setRendementPct(req.rendementPct() != null ? req.rendementPct() : BigDecimal.ZERO);
        e.setConforme(req.conforme());
        e.setSuperviseur(req.superviseur());
        e.setExpatrie(req.expatrie());
    }

    /** Collectif sous lequel s'ouvrent les comptes de rémunérations dues des agents. */
    static final String COMPTE_REMUNERATIONS = PaieComptabilisationService.COMPTE_NET_A_PAYER;

    /** Collectif sous lequel s'ouvrent les comptes d'avances des agents (audit DRH du 15/11/2026, D-06). */
    static final String COMPTE_AVANCES = PaieComptabilisationService.COMPTE_AVANCES;

    /** Ouvre le compte de l'agent au premier numéro libre sous 42211 (422111, 422112…). */
    private CompteOHADA ouvrirCompte(String nom) {
        return ouvrirSousCompte(COMPTE_REMUNERATIONS, "Personnel, rémunérations dues", libelleCompte(nom),
            "ouvert pour l'agent « " + nom + " » : crédité du net à payer de ses bulletins, débité par la note de "
                + "paie qui le règle.");
    }

    /** Ouvre le compte d'avances de l'agent au premier numéro libre sous 4211 (42111, 42112…). */
    private CompteOHADA ouvrirCompteAvance(String nom) {
        return ouvrirSousCompte(COMPTE_AVANCES, "Personnel, avances", libelleCompteAvance(nom),
            "ouvert pour l'agent « " + nom + " » : débité par la note de frais qui lui verse une avance, crédité "
                + "par la retenue de l'avance sur son bulletin.");
    }

    /** Ouvre le compte de prêt de l'agent au premier numéro libre sous 2728 (27281, 27282…). */
    private CompteOHADA ouvrirComptePret(String nom) {
        return ouvrirSousCompte(COMPTE_PRETS, "Autres prêts au personnel", libelleComptePret(nom),
            "ouvert pour l'agent « " + nom + " » : débité par la note de frais qui lui verse un prêt, crédité "
                + "par la retenue de prêt sur ses bulletins.");
    }

    /** Sous-compte au premier numéro libre : numéro du collectif suivi du rang, sans point ni zéro. */
    private CompteOHADA ouvrirSousCompte(String numeroCollectif, String intituleCollectif, String libelle,
                                         String usage) {
        CompteOHADA collectif = compteRepository.findByNumero(numeroCollectif)
            .orElseGet(() -> recreerCollectif(numeroCollectif, intituleCollectif));
        for (int rang = 1; rang <= 99_999; rang++) {
            String numero = numeroCollectif + rang;
            if (compteRepository.existsByNumero(numero)) {
                continue;
            }
            return compteRepository.save(CompteOHADA.builder()
                .numero(numero)
                .libelle(libelle)
                .type(collectif.getType())
                .classe(collectif.getClasse())
                .parent(collectif)
                .manuel(true)
                .imputable(true)
                .actif(true)
                .contenu("Sous-compte de " + numeroCollectif + " « " + collectif.getLibelle() + " », " + usage)
                .build());
        }
        throw new IllegalStateException("Plus de numéro libre sous " + numeroCollectif);
    }

    private static String libelleCompte(String nom) {
        String libelle = "Rémunérations dues : " + nom;
        return libelle.length() > 200 ? libelle.substring(0, 200) : libelle;
    }

    /**
     * Collectif absent du plan comptable (supprimé avec les comptes créés à la main, comme 42211) : recréé sous son
     * compte parent (le numéro sans son dernier chiffre, 4221 pour 42211), pour que la fiche de l'agent s'enregistre.
     */
    private CompteOHADA recreerCollectif(String numeroCollectif, String intituleCollectif) {
        String numeroParent = numeroCollectif.substring(0, numeroCollectif.length() - 1);
        CompteOHADA parent = compteRepository.findByNumero(numeroParent)
            .orElseThrow(() -> new TransitionInvalideException("Les comptes " + numeroCollectif + " et "
                + numeroParent + " manquent au plan comptable : impossible d'ouvrir le compte de l'agent."));
        log.info("Collectif {} recréé sous {} pour les comptes des agents", numeroCollectif, numeroParent);
        return compteRepository.save(CompteOHADA.builder()
            .numero(numeroCollectif)
            .libelle(intituleCollectif)
            .type(parent.getType())
            .classe(parent.getClasse())
            .parent(parent)
            .manuel(true)
            .imputable(true)
            .actif(true)
            .contenu("Sous-compte de " + numeroParent + " « " + parent.getLibelle() + " », collectif des comptes "
                + "ouverts automatiquement pour chaque agent.")
            .build());
    }

    private static String libelleComptePret(String nom) {
        String libelle = "Prêts : " + nom;
        return libelle.length() > 200 ? libelle.substring(0, 200) : libelle;
    }

    private static String libelleCompteAvance(String nom) {
        String libelle = "Avances : " + nom;
        return libelle.length() > 200 ? libelle.substring(0, 200) : libelle;
    }

    /** Collectif sous lequel s'ouvrent les comptes de prêt des agents (27281, 27282…). */
    static final String COMPTE_PRETS = PaieComptabilisationService.COMPTE_PRET_PAR_DEFAUT;

    /** « PREFIXE-001 » : le préfixe est défini par l'administrateur (Administration › Paramètres) avant toute création. */
    private String genererMatricule() {
        String prefixe = parametres.obtenirEntite().getPrefixeMatricule();
        if (prefixe == null || prefixe.isBlank()) {
            throw new TransitionInvalideException("Le préfixe du matricule n'est pas configuré : l'administrateur doit le "
                + "définir dans Administration › Paramètres avant la création des agents.");
        }
        int suivant = repository.dernierSuffixeMatricule(prefixe) + 1;
        return String.format("%s-%03d", prefixe, suivant);
    }
}
