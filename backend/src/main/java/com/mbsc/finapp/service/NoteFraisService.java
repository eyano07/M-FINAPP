package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.Budget;
import com.mbsc.finapp.domain.BulletinPaie;
import com.mbsc.finapp.domain.enums.CategorieNote;
import com.mbsc.finapp.domain.enums.OrganismePaie;
import com.mbsc.finapp.domain.Article;
import com.mbsc.finapp.domain.CamionMinerai;
import com.mbsc.finapp.domain.ChargeCamionMinerai;
import com.mbsc.finapp.domain.CompteOHADA;
import com.mbsc.finapp.domain.Entrepot;
import com.mbsc.finapp.domain.LigneNoteFrais;
import com.mbsc.finapp.domain.NoteFrais;
import com.mbsc.finapp.domain.ObservationNote;
import com.mbsc.finapp.domain.PieceJointe;
import com.mbsc.finapp.domain.ServiceBudgetaire;
import com.mbsc.finapp.domain.User;
import com.mbsc.finapp.domain.enums.Devise;
import com.mbsc.finapp.domain.enums.PrioriteNote;
import com.mbsc.finapp.domain.enums.RoleType;
import com.mbsc.finapp.domain.enums.SensTransaction;
import com.mbsc.finapp.domain.enums.StatutCamionMinerai;
import com.mbsc.finapp.domain.enums.StatutNote;
import com.mbsc.finapp.domain.enums.TypeArticle;
import com.mbsc.finapp.domain.enums.TypeNotification;
import com.mbsc.finapp.dto.budget.ControleBudgetaireRequest;
import com.mbsc.finapp.dto.budget.ControleBudgetaireResponse;
import com.mbsc.finapp.dto.notes.ActionWorkflowRequest;
import com.mbsc.finapp.dto.notes.CreerNoteReglementCamionsRequest;
import com.mbsc.finapp.dto.notes.LigneCompteRequest;
import com.mbsc.finapp.dto.notes.LigneNoteFraisRequest;
import com.mbsc.finapp.dto.notes.ModifierComptesRequest;
import com.mbsc.finapp.dto.notes.ModifierObjetRequest;
import com.mbsc.finapp.dto.notes.NoteFraisDetailResponse;
import com.mbsc.finapp.dto.notes.NoteFraisRequest;
import com.mbsc.finapp.dto.notes.NoteFraisResponse;
import com.mbsc.finapp.dto.notes.PrioriteRequest;
import com.mbsc.finapp.dto.notes.RegleVisibiliteResponse;
import com.mbsc.finapp.exception.RessourceIntrouvableException;
import com.mbsc.finapp.exception.TransitionInvalideException;
import com.mbsc.finapp.repository.ArticleRepository;
import com.mbsc.finapp.repository.BudgetRepository;
import com.mbsc.finapp.repository.CamionMineraiRepository;
import com.mbsc.finapp.repository.BulletinPaieRepository;
import com.mbsc.finapp.repository.ChargeCamionMineraiRepository;
import com.mbsc.finapp.repository.CompteOHADARepository;
import com.mbsc.finapp.repository.EmballageBoissonRepository;
import com.mbsc.finapp.repository.EntrepotRepository;
import com.mbsc.finapp.repository.NoteFraisRepository;
import com.mbsc.finapp.repository.ServiceBudgetaireRepository;
import com.mbsc.finapp.security.CurrentUserProvider;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Orchestration du cycle de vie d'une note de frais.
 *
 * <p>Machine a etats (voir {@link StatutNote}) :</p>
 * <pre>
 *   BROUILLON --soumettre(Directeur/Caissier)--> SOUMISE
 *   SOUMISE   --verifier(DFIN)----------------->  VERIFIEE_DFIN
 *   VERIFIEE_DFIN --valider(DA)--------------->   VALIDEE_DA
 *   VERIFIEE_DFIN --rejeter(DA)--------------->   REJETEE_DA
 *   VALIDEE_DA    --transmettre(DFIN)--------->   TRANSMISE_CAISSE
 *   REJETEE_DA    --resoumettre(Createur)----->   SOUMISE
 *   TRANSMISE_CAISSE --payer(Caissier)-------->   PAYEE   (gere par CaisseService)
 *   (tout etat non terminal) --annuler-------->   ANNULEE
 * </pre>
 *
 * <p>Le controle des roles est applique par {@link PreAuthorize}. Chaque
 * transition trace une {@link ObservationNote} pour l'audit.</p>
 *
 * <p><b>Cas particulier des responsables du restaurant</b> (RESP_RESTAURANT,
 * RESP_CUISINE, RESP_BAR). Ils ne créent jamais de note de frais libre : ils
 * ne peuvent soumettre qu'une note "spéciale" d'achat (une ou plusieurs
 * lignes, chacune un achat de marchandise) — de boissons et de provisions
 * pour le responsable restaurant, de provisions seulement pour le responsable
 * cuisine, de boissons seulement pour le responsable bar (voir
 * {@link PerimetreRestaurant#typesAchetables}). Cette note suit ensuite
 * exactement le même circuit que toute autre note de décaissement. Cela
 * impose tout achat de boissons ou de provisions dans le circuit
 * d'approbation DFIN/DA et son règlement par la caisse — voir
 * {@link #validerNoteRespRestaurant} et {@code CaisseService.payerNote}
 * (échange de consigne appliqué au paiement, boissons uniquement).</p>
 */
@Service
@RequiredArgsConstructor
public class NoteFraisService {

    private static final Logger log = LoggerFactory.getLogger(NoteFraisService.class);

    /** Etats depuis lesquels une annulation reste possible. */
    private static final Set<StatutNote> ANNULABLES = EnumSet.of(
        StatutNote.BROUILLON, StatutNote.SOUMISE, StatutNote.VERIFIEE_DFIN,
        StatutNote.VALIDEE_DA, StatutNote.REJETEE_DA);

    /** Types MIME acceptes pour les pieces jointes (PDF ou image). */
    private static final Set<String> MIME_AUTORISES = Set.of(
        "application/pdf", "image/jpeg", "image/jpg", "image/png", "image/webp", "image/gif");

    /** Taille maximale d'une piece jointe (alignee sur spring.servlet.multipart.max-file-size). */
    private static final long TAILLE_MAX_OCTETS = 20L * 1024 * 1024;

    private final NoteFraisRepository noteRepository;
    private final BudgetRepository budgetRepository;
    private final ControleBudgetaireService controleBudgetaire;
    private final ServiceBudgetaireRepository serviceBudgetaireRepository;
    private final CompteOHADARepository compteRepository;
    private final ArticleRepository articleRepository;
    private final EntrepotRepository entrepotRepository;
    private final EmballageBoissonRepository emballageBoissonRepository;
    /** Camions et frais accessoires rattaches a une note de reglement de minerais — voir creerReglementCamionsMinerai. */
    private final CamionMineraiRepository camionRepository;
    private final ChargeCamionMineraiRepository chargeRepository;
    private final BulletinPaieRepository bulletinPaieRepository;
    private final ReferenceGenerator referenceGenerator;
    private final CurrentUserProvider currentUser;
    private final StorageService storage;
    private final NotificationService notificationService;
    private final RoleLibelleService roleLibelleService;
    /** Fige le taux d'engagement des notes en devise lors de la transmission. */
    private final ConversionDeviseService conversionDevise;
    /** Fige le taux de TVA applicable a chaque ligne soumise a la TVA, au moment de sa saisie. */
    private final TauxTvaService tauxTvaService;

    // ---------------------------------------------------------------------
    // Lecture
    // ---------------------------------------------------------------------

    /**
     * Notes visibles par l'utilisateur, filtrees par statut, periode de
     * creation et recherche textuelle ({@link RechercheNoteFrais} : reference,
     * libelle, beneficiaire, compte d'une ligne) — chaque critere est facultatif.
     *
     * <p>La recherche s'applique apres la regle de visibilite : elle ne peut
     * jamais reveler une note que l'utilisateur n'a pas le droit de voir.</p>
     */
    @Transactional(readOnly = true)
    public List<NoteFraisResponse> lister(StatutNote statut, LocalDate du, LocalDate au,
                                          String reference, String libelle, String compte,
                                          String beneficiaire) {
        RechercheNoteFrais recherche = RechercheNoteFrais.de(reference, libelle, compte, beneficiaire);
        RegleVisibiliteNote regle = regleVisibilite();
        Long utilisateurId = currentUser.requireUserId();
        List<NoteFrais> notes = statut == null
            ? noteRepository.findAllByOrderByDateCreationDesc()
            : noteRepository.findByStatut(statut);
        return notes.stream()
            .filter(n -> regle.voit(n, utilisateurId))
            .filter(n -> dansPeriode(n, du, au))
            .filter(recherche::correspond)
            .map(NoteFraisResponse::from)
            .toList();
    }

    /**
     * Filtre optionnel par date de création (bornes incluses, l'une ou
     * l'autre — voire les deux — pouvant être omise). Comparée en date
     * locale du serveur : {@code dateCreation} est un {@code Instant}, la
     * borne saisie par l'écran un {@code LocalDate} ("aujourd'hui" par
     * défaut, voir le filtre de /notes-frais).
     */
    private boolean dansPeriode(NoteFrais n, LocalDate du, LocalDate au) {
        if (du == null && au == null) {
            return true;
        }
        LocalDate date = n.getDateCreation().atZone(ZoneId.systemDefault()).toLocalDate();
        if (du != null && date.isBefore(du)) {
            return false;
        }
        return au == null || !date.isAfter(au);
    }

    /**
     * Regle de visibilite de l'utilisateur courant : une seule regle, deduite
     * de ses roles — voir {@link RegleVisibiliteNote}, qui detaille chaque cas.
     */
    private RegleVisibiliteNote regleVisibilite() {
        return RegleVisibiliteNote.pour(autoritesCourantes());
    }

    /** Autorites Spring de l'utilisateur courant (« ROLE_ADMIN », « ROLE_DA »...). */
    private Set<String> autoritesCourantes() {
        return currentUser.requirePrincipal().getAuthorities().stream()
            .map(GrantedAuthority::getAuthority)
            .collect(Collectors.toSet());
    }

    private boolean estVisiblePourUtilisateur(NoteFrais note) {
        return regleVisibilite().voit(note, currentUser.requireUserId());
    }

    /**
     * Explique a l'utilisateur courant quelles notes il voit, et donc pourquoi
     * une note peut lui echapper (bandeau de la liste des notes de frais).
     */
    @Transactional(readOnly = true)
    public RegleVisibiliteResponse expliquerVisibilite() {
        RegleVisibiliteNote regle = regleVisibilite();
        return new RegleVisibiliteResponse(regle.estRestreinte(), regle.explication());
    }

    @Transactional(readOnly = true)
    public NoteFraisDetailResponse consulter(Long id) {
        NoteFrais note = noteRepository.findWithDetailsById(id)
            .orElseThrow(() -> RessourceIntrouvableException.of("NoteFrais", id));
        // Anti-IDOR : la meme regle de visibilite que pour la liste s'applique
        // a la consultation directe par identifiant.
        if (!estVisiblePourUtilisateur(note)) {
            throw RessourceIntrouvableException.of("NoteFrais", id);
        }
        return NoteFraisDetailResponse.from(note);
    }

    // ---------------------------------------------------------------------
    // Creation / modification (BROUILLON)
    // ---------------------------------------------------------------------

    @PreAuthorize("hasAnyRole('COMPTABLE', 'CAISSIER', 'RESP_RESTAURANT', 'RESP_CUISINE', 'RESP_BAR', 'ADMIN')")
    @Transactional
    public NoteFraisDetailResponse creer(NoteFraisRequest req) {
        User auteur = currentUser.requireUser();
        SensTransaction sens = req.sens() == null ? SensTransaction.DECAISSEMENT : req.sens();
        // Une note d'encaissement est une recette de caisse executee
        // directement par le caissier (pas de circuit DFIN/DA) : le
        // Directeur, qui peut soumettre une demande de decaissement, n'a pas
        // vocation a emettre une recette.
        if (sens == SensTransaction.ENCAISSEMENT) {
            exigerRoleCaissierOuAdmin();
        }

        NoteFrais note = NoteFrais.builder()
            .reference(referenceGenerator.pourNoteFrais())
            .objet(req.objet())
            .beneficiaire(req.beneficiaire())
            .description(req.description())
            .montant(BigDecimal.ZERO)
            .devise(req.devise() == null ? Devise.CDF : req.devise())
            .statut(StatutNote.BROUILLON)
            .sens(sens)
            .createur(auteur)
            .justificationBudget(StringUtils.hasText(req.justificationBudget()) ? req.justificationBudget().trim() : null)
            .service(sens == SensTransaction.DECAISSEMENT ? resoudreService(req.serviceId(), null) : null)
            .build();
        appliquerHorsBudget(note, sens == SensTransaction.DECAISSEMENT && req.estHorsBudget());
        if (!note.isHorsBudget()) {
            note.setBudgetSecondaire(sens == SensTransaction.DECAISSEMENT ? resoudreBudgetSecondaire(req.budgetSecondaireId(), null) : null);
        }

        construireLignes(note, req.lignes());
        note.recalculerMontant();
        validerNoteRespRestaurant(note);
        // Service d'abord (celui qui budgète les comptes de la note), puis le contrôle hors budget sur son enveloppe.
        deduireBudgetSecondaire(note);
        rattacherServiceDeduit(note);
        detecterHorsBudget(note);

        note.addObservation(observation(note, auteur, StatutNote.BROUILLON, "Creation de la note"));
        note = noteRepository.save(note);

        log.info("Note de frais creee [ref={}, montant={}, lignes={}, par={}]",
            note.getReference(), note.getMontant(), note.getLignes().size(), auteur.getEmail());
        return NoteFraisDetailResponse.from(note);
    }

    /**
     * Hôtellerie (PMS) : achat de pièces ou de prestation d'un ticket de maintenance, créé ET soumis au DFIN au nom de
     * l'utilisateur connecté (technicien ou direction de l'hébergement). La garde de rôle et la liste des comptes admis
     * sont portées par {@code PmsIntegrationService} ; le contrôle du périmètre du restaurant, qui range aussi les rôles
     * hôteliers, ne s'applique pas à cet achat. La note suit ensuite le circuit ordinaire (DFIN, DA, caisse) et son
     * contrôle budgétaire ; hors budget, elle n'est jamais bloquée (le DA décide).
     */
    @Transactional
    public NoteFraisDetailResponse creerEtSoumettreHotellerieInterne(NoteFraisRequest req) {
        User auteur = currentUser.requireUser();
        NoteFrais note = NoteFrais.builder()
            .reference(referenceGenerator.pourNoteFrais())
            .objet(req.objet())
            .beneficiaire(req.beneficiaire())
            .description(req.description())
            .montant(BigDecimal.ZERO)
            .devise(req.devise() == null ? ConversionDeviseService.DEVISE_BASE : req.devise())
            .statut(StatutNote.BROUILLON)
            .sens(SensTransaction.DECAISSEMENT)
            .createur(auteur)
            .justificationBudget(StringUtils.hasText(req.justificationBudget()) ? req.justificationBudget().trim() : null)
            .service(resoudreService(req.serviceId(), null))
            .build();
        construireLignes(note, req.lignes());
        note.recalculerMontant();
        rattacherServiceDeduit(note);
        note.addObservation(observation(note, auteur, StatutNote.BROUILLON, "Création depuis l'hôtellerie (maintenance)"));
        note = noteRepository.save(note);
        log.info("Note de maintenance (hôtellerie) créée [ref={}, montant={}, par={}]", note.getReference(), note.getMontant(),
            auteur.getEmail());
        // Appel interne : sans le mandataire Spring, donc sans la garde @PreAuthorize de soumettre (portée par l'appelant).
        return soumettre(note.getId(), new ActionWorkflowRequest("Demande d'achat de la maintenance (hôtellerie)"));
    }

    /**
     * Achat interne (consommables...) : note de décaissement créée ET soumise au DFIN au nom de l'utilisateur connecté,
     * dont la garde de rôle est portée par l'appelant. Elle suit ensuite le circuit ordinaire (DFIN, DA, DFIN, caisse) ;
     * au paiement, ses lignes d'achat entrent en stock, et un retour de fonds en ressort la quantité rendue.
     */
    @Transactional
    public NoteFraisDetailResponse creerEtSoumettreAchatInterne(NoteFraisRequest req, String origine, String commentaireSoumission) {
        User auteur = currentUser.requireUser();
        NoteFrais note = NoteFrais.builder()
            .reference(referenceGenerator.pourNoteFrais())
            .objet(req.objet())
            .beneficiaire(req.beneficiaire())
            .description(req.description())
            .montant(BigDecimal.ZERO)
            .devise(req.devise() == null ? ConversionDeviseService.DEVISE_BASE : req.devise())
            .statut(StatutNote.BROUILLON)
            .sens(SensTransaction.DECAISSEMENT)
            .createur(auteur)
            .justificationBudget(StringUtils.hasText(req.justificationBudget()) ? req.justificationBudget().trim() : null)
            .service(resoudreService(req.serviceId(), null))
            .build();
        construireLignes(note, req.lignes());
        note.recalculerMontant();
        rattacherServiceDeduit(note);
        note.addObservation(observation(note, auteur, StatutNote.BROUILLON, "Création : " + origine));
        note = noteRepository.save(note);
        log.info("Note d'achat interne créée [ref={}, montant={}, origine={}, par={}]", note.getReference(), note.getMontant(),
            origine, auteur.getEmail());
        return soumettre(note.getId(), new ActionWorkflowRequest(commentaireSoumission));
    }

    /** Statut d'une note (lecture pour l'hôtellerie, qui en suit l'avancement sur son ticket). */
    @Transactional(readOnly = true)
    public NoteFraisDetailResponse lireInterne(Long id) {
        return NoteFraisDetailResponse.from(charger(id));
    }

    @PreAuthorize("hasAnyRole('COMPTABLE', 'CAISSIER', 'RESP_RESTAURANT', 'RESP_CUISINE', 'RESP_BAR', 'ADMIN')")
    @Transactional
    public NoteFraisDetailResponse modifier(Long id, NoteFraisRequest req) {
        NoteFrais note = charger(id);
        exigerEtat(note, StatutNote.BROUILLON, "modifier");
        exigerCreateur(note);
        exigerNoteStandard(note, "modifier la note");

        note.setObjet(req.objet());
        note.setBeneficiaire(req.beneficiaire());
        note.setDescription(req.description());
        note.setDevise(req.devise() == null ? Devise.CDF : req.devise());
        note.setJustificationBudget(StringUtils.hasText(req.justificationBudget()) ? req.justificationBudget().trim() : null);
        note.setService(note.getSens() == SensTransaction.DECAISSEMENT ? resoudreService(req.serviceId(), note.getService()) : null);
        appliquerHorsBudget(note, note.getSens() == SensTransaction.DECAISSEMENT && req.estHorsBudget());
        note.setBudgetSecondaire(note.getSens() == SensTransaction.DECAISSEMENT && !note.isHorsBudget()
            ? resoudreBudgetSecondaire(req.budgetSecondaireId(), note.getBudgetSecondaire()) : null);

        List<LigneNoteFrais> nouvelles = creerLignes(req.lignes(), note.getSens());
        note.remplacerLignes(nouvelles);
        note.recalculerMontant();
        validerNoteRespRestaurant(note);
        // Service d'abord (celui qui budgète les comptes de la note), puis le contrôle hors budget sur son enveloppe.
        deduireBudgetSecondaire(note);
        rattacherServiceDeduit(note);
        detecterHorsBudget(note);

        log.info("Note de frais modifiee [ref={}, montant={}]", note.getReference(), note.getMontant());
        return NoteFraisDetailResponse.from(note);
    }

    /**
     * Cree, pour la logistique, une note de reglement de la dette
     * fournisseur d'un ou plusieurs camions de minerais et/ou de leurs frais
     * accessoires deja postes (transport, peage, pont bascule...) — une
     * ligne par element, toutes imputees au compte Fournisseurs (4011).
     * Contrairement a {@link #creer}, la note est immediatement soumise au
     * DFIN (BROUILLON -> SOUMISE en un seul geste, cote ecran) : la
     * logistique ne compose pas une note comme un comptable, elle demande le
     * paiement d'une dette, constatee ou non.
     *
     * <p>Un camion encore A_VALIDER peut etre selectionne, pour le montant
     * TTC estime au taux du jour de reception (voir {@link
     * #detteEstimee}) : c'est precisement le paiement de cette note, en bout
     * de circuit, qui constatera son achat — voir {@code MineraiService
     * .finaliserReglementNoteInterne}. La validation et le reglement ne sont
     * plus deux actions separees de la caisse : ils n'en font plus qu'une,
     * au bout du circuit logistique -> DFIN -> DA -> DFIN -> tresorerie.</p>
     *
     * <p>Un frais accessoire, en revanche, n'est proposable que s'il est
     * deja poste (piece non nulle, voir {@link
     * MineraiService#listerChargesARegler}) : un frais encore en attente
     * n'a pas de dette reelle a solder tant que son camion n'est pas valide
     * — il rejoint la dette de son camion automatiquement des que celui-ci
     * l'est (rejoue par {@code MineraiService#validerAchatInterne}), et
     * pourra alors etre inclus dans une note ulterieure.</p>
     *
     * <p>Chaque camion et chaque frais selectionnes sont rattaches a la note
     * ({@code CamionMinerai.noteFraisReglement}, {@code ChargeCamionMinerai
     * .noteFraisReglement}) pour empecher de figurer dans une seconde
     * demande tant que celle-ci est en cours — voir {@link
     * MineraiService#listerARegler} et {@link
     * MineraiService#listerChargesARegler}. Le lien est libere si la note
     * est annulee ({@link #annuler}).</p>
     *
     * <p>Le fournisseur du minerais et le prestataire des frais accessoires
     * (transport, peage...) n'etant generalement pas la meme partie, cette
     * methode cree <b>jusqu'a deux notes independantes</b>, chacune avec son
     * propre beneficiaire et son propre circuit d'approbation : une pour
     * {@code camionIds}, une pour l'ensemble des frais a regler. Cet
     * ensemble regroupe {@code chargeIds} (selection explicite, ecran "Frais
     * connexes a regler", pour des charges sur des camions deja regles) ET
     * <b>automatiquement</b> tout frais non solde et non deja rattache
     * portant sur un camion de {@code camionIds} — poste ou encore en
     * attente. Inutile pour la logistique d'aller chercher ces derniers dans
     * un second ecran : poster une charge deja reglee (rejoue par {@code
     * MineraiService#validerAchatInterne} des que le camion est valide) ou
     * regler une charge encore en attente sont deux operations
     * independantes, sans risque d'incoherence comptable.</p>
     *
     * <p>Chaque camion et chaque frais retenus sont rattaches a leur note
     * ({@code CamionMinerai.noteFraisReglement}, {@code ChargeCamionMinerai
     * .noteFraisReglement}) pour empecher de figurer dans une seconde
     * demande tant que celle-ci est en cours — voir {@link
     * MineraiService#listerARegler} et {@link
     * MineraiService#listerChargesARegler}. Le lien est libere si la note
     * est annulee ({@link #annuler}).</p>
     *
     * @return une note (camions seuls, ou frais seuls) ou deux (les deux
     *         ensembles sont non vides) — jamais une liste vide, l'absence
     *         totale de selection est refusee plus haut.
     */
    @PreAuthorize("hasAnyRole('LOGISTIQUE', 'ADMIN')")
    @Transactional
    public List<NoteFraisDetailResponse> creerReglementCamionsMinerai(CreerNoteReglementCamionsRequest req) {
        User auteur = currentUser.requireUser();
        List<Long> camionIds = req.camionIds() == null ? List.of() : req.camionIds();
        List<Long> chargeIdsExplicites = req.chargeIds() == null ? List.of() : req.chargeIds();
        if (camionIds.isEmpty() && chargeIdsExplicites.isEmpty()) {
            throw new IllegalArgumentException("Selectionnez au moins un camion ou un frais a regler.");
        }

        List<CamionMinerai> camions = camionRepository.findAllById(camionIds);
        if (camions.size() != camionIds.size()) {
            throw new RessourceIntrouvableException("Un ou plusieurs camions selectionnes sont introuvables.");
        }
        for (CamionMinerai camion : camions) {
            if (camion.isRegle()) {
                throw new IllegalArgumentException("Le camion " + camion.designation() + " est deja regle.");
            }
            if (camion.getNoteFraisReglement() != null) {
                throw new IllegalArgumentException(
                    "Le camion " + camion.designation() + " a deja une note de reglement en cours ("
                    + camion.getNoteFraisReglement().getReference() + ").");
            }
        }

        List<ChargeCamionMinerai> chargesExplicites = chargeRepository.findAllById(chargeIdsExplicites);
        if (chargesExplicites.size() != chargeIdsExplicites.size()) {
            throw new RessourceIntrouvableException("Un ou plusieurs frais selectionnes sont introuvables.");
        }
        for (ChargeCamionMinerai charge : chargesExplicites) {
            if (charge.isRegle()) {
                throw new IllegalArgumentException("Le frais « " + charge.getLibelle() + " » est deja regle.");
            }
            if (charge.getNoteFraisReglement() != null) {
                throw new IllegalArgumentException(
                    "Le frais « " + charge.getLibelle() + " » a deja une note de reglement en cours ("
                    + charge.getNoteFraisReglement().getReference() + ").");
            }
        }

        // Frais rattaches automatiquement aux camions selectionnes (postes ou
        // encore en attente) — fusionnes sans doublon avec la selection
        // explicite ci-dessus.
        Map<Long, ChargeCamionMinerai> chargesParId = new LinkedHashMap<>();
        chargesExplicites.forEach(c -> chargesParId.put(c.getId(), c));
        if (!camionIds.isEmpty()) {
            chargeRepository.findByCamionIdInAndRegleFalseAndNoteFraisReglementIsNull(camionIds)
                .forEach(c -> chargesParId.putIfAbsent(c.getId(), c));
        }
        List<ChargeCamionMinerai> charges = new ArrayList<>(chargesParId.values());

        List<NoteFraisDetailResponse> resultats = new ArrayList<>();
        if (!camions.isEmpty()) {
            if (!StringUtils.hasText(req.beneficiaireCamions())) {
                throw new IllegalArgumentException("Le bénéficiaire des camions est obligatoire.");
            }
            resultats.add(creerNoteCamions(camions, req.beneficiaireCamions(), req.description(), auteur));
        }
        if (!charges.isEmpty()) {
            if (!StringUtils.hasText(req.beneficiaireFrais())) {
                throw new IllegalArgumentException("Le bénéficiaire des frais connexes est obligatoire.");
            }
            resultats.add(creerNoteFrais(charges, req.beneficiaireFrais(), req.description(), auteur));
        }
        return resultats;
    }

    private NoteFraisDetailResponse creerNoteCamions(
            List<CamionMinerai> camions, String beneficiaire, String description, User auteur) {
        List<LigneNoteFraisRequest> lignesReq = camions.stream()
            .map(c -> new LigneNoteFraisRequest(
                detteEstimee(c), COMPTE_FOURNISSEURS,
                "Camion " + c.getPlaque() + " - " + c.getArticle().getLibelle(),
                false, null, null, null, null, false, null, null, null))
            .toList();
        String objet = camions.size() == 1
            ? "Règlement fournisseur minerais - camion " + camions.get(0).getPlaque()
            : "Règlement fournisseur minerais - " + camions.size() + " camions";

        NoteFrais note = creerEtSoumettreNoteReglement(objet, beneficiaire, description, lignesReq, auteur);
        camions.forEach(c -> c.setNoteFraisReglement(note));
        camionRepository.saveAll(camions);

        log.info("Note de reglement camions minerais creee et soumise [ref={}, montant={}, camions={}, par={}]",
            note.getReference(), note.getMontant(), camions.size(), auteur.getEmail());
        return notifierEtRepondre(note);
    }

    private NoteFraisDetailResponse creerNoteFrais(
            List<ChargeCamionMinerai> charges, String beneficiaire, String description, User auteur) {
        List<LigneNoteFraisRequest> lignesReq = charges.stream()
            .map(ch -> new LigneNoteFraisRequest(
                ch.getMontant(), COMPTE_FOURNISSEURS,
                ch.getLibelle() + " - camion " + ch.getCamion().getPlaque(),
                false, null, null, null, null, false, null, null, null))
            .toList();
        String objet = charges.size() == 1
            ? "Règlement frais connexes minerais - " + charges.get(0).getLibelle()
                + " (camion " + charges.get(0).getCamion().getPlaque() + ")"
            : "Règlement frais connexes minerais - " + charges.size() + " frais";

        NoteFrais note = creerEtSoumettreNoteReglement(objet, beneficiaire, description, lignesReq, auteur);
        charges.forEach(c -> c.setNoteFraisReglement(note));
        chargeRepository.saveAll(charges);

        log.info("Note de reglement frais connexes minerais creee et soumise [ref={}, montant={}, frais={}, par={}]",
            note.getReference(), note.getMontant(), charges.size(), auteur.getEmail());
        return notifierEtRepondre(note);
    }

    /**
     * Crée et soumet au DFIN une note de paie ou une note fiscale sur salaires (module DRH) : mêmes
     * mécanismes que les notes de règlement minerai (lignes sur des comptes de dette, devise de base,
     * contrôle budgétaire relevé pour mémoire — une dette de classe 4 n'est pas une dépense budgétaire).
     * Appelée uniquement par {@code PaieNoteService}, qui porte le contrôle de rôle et les vérifications
     * propres à la paie.
     */
    @Transactional
    public NoteFrais creerEtSoumettreNotePaieInterne(CategorieNote categorie, int mois, int annee,
            OrganismePaie organisme, String objet, String beneficiaire, String description,
            List<LigneNoteFraisRequest> lignesReq) {
        User auteur = currentUser.requireUser();
        NoteFrais note = creerEtSoumettreNoteReglement(objet, beneficiaire, description, lignesReq, auteur);
        note.setCategorie(categorie);
        note.setPaieMois(mois);
        note.setPaieAnnee(annee);
        note.setOrganismePaie(organisme);
        notifierEtRepondre(note);
        log.info("Note de paie creee et soumise [ref={}, categorie={}, organisme={}, periode={}/{}, montant={}, par={}]",
            note.getReference(), categorie, organisme, mois, annee, note.getMontant(), auteur.getEmail());
        return note;
    }

    /** Les comptes et lignes des notes de paie sont fixés par le système (voir {@link CategorieNote}). */
    private static void exigerNoteStandard(NoteFrais note, String action) {
        if (note.getCategorie() != null && note.getCategorie() != CategorieNote.STANDARD) {
            throw new TransitionInvalideException("Impossible de " + action + " : cette note de "
                + (note.getCategorie() == CategorieNote.PAIE ? "paie" : "versement fiscal")
                + " est générée par le module DRH, ses comptes et montants découlent des bulletins. "
                + "Pour la corriger, annulez-la puis recréez-la depuis l'écran des bulletins de paie.");
        }
    }

    private NoteFrais creerEtSoumettreNoteReglement(String objet, String beneficiaire, String description,
            List<LigneNoteFraisRequest> lignesReq, User auteur) {
        NoteFrais note = NoteFrais.builder()
            .reference(referenceGenerator.pourNoteFrais())
            .objet(objet)
            .beneficiaire(beneficiaire)
            .description(description)
            .montant(BigDecimal.ZERO)
            // Les montants des camions et des frais (prix d'achat, dette
            // fournisseur) sont deja en devise de base (USD) : aucune
            // conversion a faire.
            .devise(ConversionDeviseService.DEVISE_BASE)
            .statut(StatutNote.BROUILLON)
            .sens(SensTransaction.DECAISSEMENT)
            .createur(auteur)
            .build();
        construireLignes(note, lignesReq);
        note.recalculerMontant();
        note.addObservation(observation(note, auteur, StatutNote.BROUILLON, "Creation de la note"));
        return noteRepository.save(note);
    }

    private NoteFraisDetailResponse notifierEtRepondre(NoteFrais note) {
        // Reglement d'une dette fournisseur (4011) : pas une depense budgetaire, le statut est releve pour memoire.
        ControleBudgetaireResponse controle = appliquerControleBudgetaire(note);
        NoteFraisDetailResponse reponse = appliquer(note, StatutNote.SOUMISE, null, "Soumission");
        notificationService.notifierRole(RoleType.DFIN, TypeNotification.NOTE_SOUMISE,
            "Note à vérifier", note.getReference() + " — " + note.getObjet() + mentionService(note) + mentionHorsBudget(controle),
            "/notes-frais/" + note.getId(), note);
        notifierComptableNoteLogistique(note);
        return reponse;
    }

    /**
     * Note de la logistique (02/12/2026) : le comptable est prévenu à chaque soumission (achat de consommables, note
     * saisie à l'écran...), il peut en corriger les comptes d'imputation.
     */
    private void notifierComptableNoteLogistique(NoteFrais note) {
        if (ReimputationNote.noteLogistique(note)) {
            notificationService.notifierRole(RoleType.COMPTABLE, TypeNotification.NOTE_SOUMISE,
                "Nouvelle note de la logistique", note.getReference() + " — " + note.getObjet() + mentionService(note)
                    + " : vérifiez-en les comptes d'imputation.", "/notes-frais/" + note.getId(), note);
        }
    }

    /** Compte Fournisseurs, meme convention que {@code MineraiService.COMPTE_FOURNISSEURS}. */
    private static final String COMPTE_FOURNISSEURS = "4011";

    /**
     * Dette fournisseur reelle (achat deja valide) ou, pour un camion encore
     * A_VALIDER, estimee TTC au taux de TVA du jour de reception — meme
     * calcul que {@code MineraiService.detteEstimee}, duplique ici plutot
     * qu'expose : ce service ne reagit qu'aux repositories des domaines
     * qu'il touche (voir {@code ArticleRepository}, {@code
     * EntrepotRepository}), jamais a leurs services.
     */
    private BigDecimal detteEstimee(CamionMinerai c) {
        if (c.getStatut() != StatutCamionMinerai.A_VALIDER) {
            return c.detteFournisseur();
        }
        BigDecimal prixHt = c.getPrixAchat();
        if (!c.getArticle().isSoumisTva()) {
            return prixHt;
        }
        BigDecimal tva = prixHt.multiply(tauxTvaService.tauxALaDate(c.getDateReception()))
            .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        return prixHt.add(tva);
    }

    /**
     * Les responsables du restaurant ne creent jamais de note de frais libre : leurs
     * seules notes "speciales" possibles sont un achat de boissons et/ou de
     * provisions — une ou plusieurs lignes, chacune un achat de marchandise,
     * en decaissement (plusieurs produits receptionnes ensemble, ex. chez un
     * meme fournisseur, tiennent alors sur une seule note) — et chacun dans
     * son domaine : le responsable cuisine achete des provisions, le
     * responsable bar des boissons, le responsable restaurant les deux
     * ({@link PerimetreRestaurant#typesAchetables}). Toute autre forme
     * (depense libre, article d'un autre type ou d'un autre domaine) est
     * refusee, sans quoi le role deviendrait une porte d'entree generale vers
     * les notes de frais.
     */
    private void validerNoteRespRestaurant(NoteFrais note) {
        if (!estRoleRestaurantSeul()) {
            return;
        }
        Set<TypeArticle> autorises = PerimetreRestaurant.typesAchetables(autoritesCourantes());
        String achats = PerimetreRestaurant.libelleAchats(autorises);
        if (note.getSens() != SensTransaction.DECAISSEMENT) {
            throw new IllegalArgumentException(
                "Votre rôle ne permet de créer qu'une note d'achat de " + achats + " (décaissement)");
        }
        if (note.getLignes().isEmpty()) {
            throw new IllegalArgumentException(
                "Une note d'achat de " + achats + " doit comporter au moins une ligne");
        }
        for (LigneNoteFrais ligne : note.getLignes()) {
            // Le transport et la manutention accompagnent l'achat : leur ligne
            // est déjà contrôlée (une seule, avec au moins un achat) par
            // imputerFraisApproche.
            if (ligne.isFraisApproche()) {
                continue;
            }
            TypeArticle type = ligne.getArticle() == null ? null : ligne.getArticle().getType();
            if (!ligneAchatAdmise(ligne.isAchatMarchandise(), type, autorises)) {
                throw new IllegalArgumentException(
                    "Votre rôle ne permet de créer qu'une note d'achat de " + achats
                        + " (achat de marchandise, article de type " + PerimetreRestaurant.libelleTypes(autorises) + ")");
            }
            // L'echange de consigne n'a de sens que pour une boisson consignee :
            // une provision n'a jamais de conditionnement, la verification serait
            // un faux refus sans rapport avec sa propre nature.
            if (type == TypeArticle.BOISSON && ligne.isEchangeConsigne() && ligne.getArticle().isSansConsigne()) {
                throw new IllegalArgumentException(
                    "« " + ligne.getArticle().getLibelle() + " » est une boisson sans consigne : son achat ne rend pas de "
                        + "bouteilles vides (décochez l'échange de consigne)");
            }
            if (type == TypeArticle.BOISSON && ligne.isEchangeConsigne()
                && !emballageBoissonRepository.existsByArticleBoissonId(ligne.getArticle().getId())) {
                throw new IllegalArgumentException(
                    "La boisson \"" + ligne.getArticle().getLibelle() + "\" n'a pas de conditionnement défini : "
                        + "créez-le avant de demander l'échange de consigne");
            }
        }
    }

    /**
     * Une ligne de la note d'un responsable du restaurant est admise si c'est un achat de marchandise d'un type
     * que son role peut acheter (cuisine : provisions ; bar : boissons ; responsable global : les deux).
     */
    static boolean ligneAchatAdmise(boolean achatMarchandise, TypeArticle type, Set<TypeArticle> autorises) {
        return achatMarchandise && type != null && autorises.contains(type);
    }

    /**
     * true si l'utilisateur courant n'a QUE des roles du restaurant (RESP_RESTAURANT, RESP_CUISINE, RESP_BAR : pas
     * COMPTABLE/CAISSIER/DFIN/DA/DG/ADMIN).
     */
    private boolean estRoleRestaurantSeul() {
        return RegleVisibiliteNote.estRoleRestaurantSeul(autoritesCourantes());
    }

    /**
     * Le DFIN reaffecte le compte d'imputation d'une ou plusieurs lignes lors
     * de la verification d'une note soumise (SOUMISE), sans devoir en etre le
     * createur : il corrige ainsi une erreur d'imputation avant transmission
     * au DA, sans renvoyer la note a l'employe pour un nouveau cycle de
     * soumission. N'altere ni le montant des lignes ni l'etat du workflow.
     */
    @PreAuthorize("hasAnyRole('DFIN', 'COMPTABLE')")
    @Transactional
    public NoteFraisDetailResponse modifierComptesLignes(Long id, ModifierComptesRequest req) {
        NoteFrais note = charger(id);
        exigerEtat(note, StatutNote.SOUMISE, "modifier les comptes d'imputation");
        exigerNoteStandard(note, "modifier les comptes d'imputation");
        // Comptable (02/12/2026) : les comptes des notes de la logistique seulement ; le DFIN, ceux de toute note soumise.
        boolean dfin = autoritesCourantes().contains("ROLE_DFIN");
        if (!dfin && !ReimputationNote.noteLogistique(note)) {
            throw new org.springframework.security.access.AccessDeniedException(
                "Le comptable ne corrige que les comptes des notes de la logistique ; les autres notes, le "
                + libelle(RoleType.DFIN) + " les corrige à la vérification.");
        }

        User auteur = currentUser.requireUser();
        StringBuilder trace = new StringBuilder("Comptes d'imputation modifies : ");
        for (int i = 0; i < req.lignes().size(); i++) {
            LigneCompteRequest ligneReq = req.lignes().get(i);
            LigneNoteFrais ligne = note.getLignes().stream()
                .filter(l -> l.getId().equals(ligneReq.ligneId()))
                .findFirst()
                .orElseThrow(() -> RessourceIntrouvableException.of("LigneNoteFrais", ligneReq.ligneId()));
            CompteOHADA nouveauCompte = resoudreCompte(ligneReq.compteImputation());
            boolean reimputable = ReimputationNote.reimputable(ligne, note);
            if (reimputable) {
                exigerContrepartieDecaissement(note.getSens(), nouveauCompte);
            }
            if (!reimputable) {
                // Le compte d'une ligne d'achat de marchandise découle de
                // l'article (son compte d'achat 601x/602x) : au paiement, la
                // marchandise entre aussi en stock par une seconde écriture.
                // Réimputée vers le compte de stock, la ligne le débiterait
                // une seconde fois — stock doublé au bilan, achat absent du
                // résultat, balance pourtant équilibrée. Même règle pour les
                // frais de transport et manutention, dont le compte découle
                // de la nature des achats (6015 ou 6025) et qui entrent eux
                // aussi dans le coût du stock.
                boolean inchange = nouveauCompte != null && ligne.getCompteImputation() != null
                    && nouveauCompte.getId().equals(ligne.getCompteImputation().getId());
                if (!inchange) {
                    throw new IllegalArgumentException(ligne.isFraisApproche()
                        ? "La ligne " + ligne.getId() + " porte les frais de transport et manutention des achats : "
                          + "son compte découle de la nature des achats et ne se réimpute pas ici."
                        : "La ligne " + ligne.getId() + " est un achat de marchandise : son compte découle de "
                          + "l'article et ne se réimpute pas ici. Corrigez au besoin le compte d'achat de l'article.");
                }
                continue;
            }
            String ancien = ligne.getCompteImputation() != null ? ligne.getCompteImputation().getNumero() : "(aucun)";
            String nouveau = nouveauCompte != null ? nouveauCompte.getNumero() : "(aucun)";
            ligne.setCompteImputation(nouveauCompte);
            if (i > 0) trace.append(" ; ");
            trace.append("ligne ").append(ligne.getId()).append(" : ").append(ancien).append(" -> ").append(nouveau);
        }
        note.addObservation(observation(note, auteur, note.getStatut(), trace.toString()));
        appliquerControleBudgetaire(note);
        note = noteRepository.saveAndFlush(note);

        log.info("Note {} : comptes d'imputation modifies par le DFIN (par {})",
            note.getReference(), auteur.getEmail());
        return NoteFraisDetailResponse.from(note);
    }

    /**
     * Le DFIN corrige le libelle (objet) d'une note soumise (SOUMISE), sans
     * devoir en etre le createur : une saisie maladroite ou une faute de
     * frappe de l'employe ne doit pas obliger a renvoyer la note pour un
     * nouveau cycle de soumission. Memes garanties que
     * {@link #modifierComptesLignes} : trace dans les observations, n'altere
     * ni le montant ni l'etat du workflow.
     */
    @PreAuthorize("hasRole('DFIN')")
    @Transactional
    public NoteFraisDetailResponse modifierObjet(Long id, ModifierObjetRequest req) {
        NoteFrais note = charger(id);
        exigerEtat(note, StatutNote.SOUMISE, "modifier le libellé");

        User auteur = currentUser.requireUser();
        String ancien = note.getObjet();
        String nouveau = req.objet().trim();
        note.setObjet(nouveau);
        note.addObservation(observation(note, auteur, note.getStatut(),
            "Libellé modifié : \"" + ancien + "\" → \"" + nouveau + "\""));
        note = noteRepository.saveAndFlush(note);

        log.info("Note {} : libellé modifié par le DFIN (par {})", note.getReference(), auteur.getEmail());
        return NoteFraisDetailResponse.from(note);
    }

    /** Construit et rattache les lignes de depense a une note neuve. */
    private void construireLignes(NoteFrais note, List<LigneNoteFraisRequest> lignesReq) {
        for (LigneNoteFrais l : creerLignes(lignesReq, note.getSens())) {
            note.addLigne(l);
        }
    }

    /** Compte de TVA récupérable, pour une ligne de décaissement soumise à la TVA. */
    private static final String COMPTE_TVA_ACHATS = "4452";
    /**
     * Compte de TVA collectée, pour une ligne d'encaissement soumise à la TVA —
     * le même que celui des ventes. Lui appliquer 4452 faisait apparaître la
     * TVA d'une recette comme une baisse de TVA récupérable dans la
     * déclaration (TvaService sépare collectée 443x et déductible 445x).
     */
    private static final String COMPTE_TVA_VENTES = VenteService.COMPTE_TVA_FACTUREE;
    /**
     * Comptes par défaut d'un article de marchandise créé à la volée depuis
     * une note de frais : les trois que {@link #creerLignes} exige ensuite
     * (stock, variation de stock, achat). Ne renseigner que le compte de
     * stock faisait échouer la création à chaque fois, sur la garde même qui
     * suit.
     */
    private static final String COMPTE_STOCK_PAR_DEFAUT = "3111";
    private static final String COMPTE_VARIATION_PAR_DEFAUT = "6031";
    private static final String COMPTE_ACHAT_PAR_DEFAUT = "6011";

    private List<LigneNoteFrais> creerLignes(List<LigneNoteFraisRequest> lignesReq, SensTransaction sens) {
        String compteTvaDuSens = sens == SensTransaction.ENCAISSEMENT ? COMPTE_TVA_VENTES : COMPTE_TVA_ACHATS;
        // Entreprise non assujettie : ni TVA collectée ni TVA récupérable. La TVA payée
        // au fournisseur fait partie de la charge : le montant saisi est le montant payé.
        boolean assujetti = tauxTvaService.estAssujetti();
        List<LigneNoteFrais> lignes = new ArrayList<>();
        int ordre = 1;
        for (LigneNoteFraisRequest l : lignesReq) {
            boolean soumisTva = assujetti && Boolean.TRUE.equals(l.soumisTva());
            boolean fraisApproche = Boolean.TRUE.equals(l.fraisApproche());

            boolean achatMarchandise = Boolean.TRUE.equals(l.achatMarchandise());
            if (fraisApproche && achatMarchandise) {
                throw new IllegalArgumentException(
                    "Une ligne ne peut pas être à la fois un achat de marchandise et des frais de transport et manutention.");
            }
            CompteOHADA compteImputation;
            Article article = null;
            Entrepot entrepot = null;
            if (achatMarchandise) {
                if ((l.articleId() == null && !StringUtils.hasText(l.articleNom()))
                    || l.quantiteMarchandise() == null || l.quantiteMarchandise().signum() <= 0) {
                    throw new IllegalArgumentException(
                        "Un achat de marchandise nécessite un article et une quantité positive.");
                }
                article = l.articleId() != null
                    ? articleRepository.findById(l.articleId())
                        .orElseThrow(() -> RessourceIntrouvableException.of("Article", l.articleId()))
                    : trouverOuCreerArticle(l.articleNom());
                if (article.getType() == TypeArticle.SERVICE) {
                    throw new IllegalArgumentException(
                        "L'article \"" + article.getLibelle() + "\" est un service : il n'a pas de stock.");
                }
                // Consommable non stockable (605x) : quantités suivies sans compte de stock ni de variation.
                if (!StockService.suiviHorsComptabilite(article)
                    && (article.getCompteStock() == null || article.getCompteCharge() == null)) {
                    throw new IllegalArgumentException(
                        "Le compte de stock et le compte de variation de stock doivent être définis pour l'article \""
                        + article.getLibelle() + "\".");
                }
                if (article.getCompteAchat() == null) {
                    throw new IllegalArgumentException(
                        "Aucun compte d'achat n'est défini pour l'article \"" + article.getLibelle() + "\".");
                }
                // L'entrepot n'est plus choisi par l'utilisateur : une seule
                // destination possible en pratique, retenue automatiquement.
                entrepot = l.entrepotId() != null
                    ? entrepotRepository.findById(l.entrepotId())
                        .orElseThrow(() -> RessourceIntrouvableException.of("Entrepot", l.entrepotId()))
                    : entrepotRepository.findFirstByActifTrueOrderByIdAsc()
                        .orElseThrow(() -> new IllegalStateException(
                            "Aucun entrepôt actif n'est configuré : impossible de réceptionner la marchandise."));
                // Le compte d'ACHAT (601x) est débité au paiement — jamais le
                // compte de stock : un achat au comptant s'impute en deux
                // écritures indissociables, conformes à l'inventaire permanent
                // du SYSCOHADA révisé (D 601x/C règlement ici, puis D 311x/C
                // 6031 à l'entrée en stock — voir StockService
                // .entreesDepuisNoteFraisInterne). Imputer directement le
                // compte de stock au règlement (comme une version antérieure
                // le faisait) produisait un bilan juste mais un compte de
                // résultat faux : ni l'achat (601) ni sa variation de stock
                // (6031) n'y apparaissaient jamais.
                compteImputation = article.getCompteAchat();
            } else if (fraisApproche) {
                // Compte fixé après la boucle, selon la nature des achats de la note.
                compteImputation = null;
            } else {
                compteImputation = resoudreCompte(l.compteImputation());
                exigerContrepartieDecaissement(sens, compteImputation);
            }

            lignes.add(LigneNoteFrais.builder()
                .montant(l.montant())
                .compteImputation(compteImputation)
                .description(l.description())
                .ordre(ordre++)
                .achatMarchandise(achatMarchandise)
                .quantiteMarchandise(achatMarchandise ? l.quantiteMarchandise() : null)
                .article(article)
                .entrepot(entrepot)
                .echangeConsigne(achatMarchandise && Boolean.TRUE.equals(l.echangeConsigne()))
                .fraisApproche(fraisApproche)
                .amortissable(!achatMarchandise && compteImputation != null && compteImputation.getNumero().matches("2[1-4].*")
                    ? !Boolean.FALSE.equals(l.amortissable()) : null)
                // Compte « Projet … » : la quantité achetée entre dans la fiche de stock du projet au paiement (V167).
                .quantiteProjet(!achatMarchandise && compteImputation != null
                    && com.mbsc.finapp.service.projet.ComptesProjetService.estCompteProjet(compteImputation.getLibelle())
                    && l.quantiteProjet() != null && l.quantiteProjet().signum() > 0 ? l.quantiteProjet() : null)
                .soumisTva(soumisTva)
                // Le compte de TVA n'est pas choisi par l'utilisateur : il
                // découle du sens de la note (récupérable ou collectée).
                .compteTva(soumisTva ? resoudreCompte(compteTvaDuSens) : null)
                // Figé à la saisie : le montant TTC annoncé sur la note ne
                // doit pas bouger si le taux légal change avant le paiement.
                .tauxTvaApplique(soumisTva ? tauxTvaService.tauxALaDate(java.time.LocalDate.now()) : null)
                .build());
        }
        imputerFraisApproche(lignes, sens);
        return lignes;
    }

    /** Frais sur achats de marchandises (boissons, marchandises revendues). */
    private static final String COMPTE_FRAIS_ACHATS_MARCHANDISES = "6015";
    /** Frais sur achats de matières premières (provisions de cuisine). */
    private static final String COMPTE_FRAIS_ACHATS_MATIERES = "6025";
    /** Frais d'achat des consommables (02/12/2026) : compte « Courses de Service » sous 618, créé s'il n'existe pas. */
    public static final String COMPTE_FRAIS_CONSOMMABLES_PARENT = "618";
    public static final String LIBELLE_FRAIS_CONSOMMABLES = "Courses de Service";

    /**
     * Impute la ligne de frais d'approche (transport, manutention) d'une note
     * d'achat. Son compte n'est pas choisi à l'écran : il découle de ce que la
     * note achète — 6025 « Frais sur achats » de matières premières si elle
     * contient une provision, 6015 « Frais sur achats » de marchandises sinon —
     * comme le compte d'une ligne d'achat découle de son article. Au paiement,
     * son montant est réparti sur le coût d'entrée en stock des articles
     * achetés (voir RegleTresorerieService.construireLignesDebitDepuisNote).
     */
    private void imputerFraisApproche(List<LigneNoteFrais> lignes, SensTransaction sens) {
        List<LigneNoteFrais> frais = lignes.stream().filter(LigneNoteFrais::isFraisApproche).toList();
        if (frais.isEmpty()) {
            return;
        }
        if (sens == SensTransaction.ENCAISSEMENT) {
            throw new IllegalArgumentException(
                "Des frais de transport et manutention ne s'ajoutent qu'à une note d'achat (décaissement).");
        }
        if (frais.size() > 1) {
            throw new IllegalArgumentException(
                "Une note ne porte qu'une seule ligne de frais de transport et manutention.");
        }
        List<LigneNoteFrais> achats = lignes.stream().filter(LigneNoteFrais::isAchatMarchandise).toList();
        if (achats.isEmpty()) {
            throw new IllegalArgumentException(
                "Des frais de transport et manutention se répartissent sur des achats de marchandise : "
                + "la note n'en contient aucun.");
        }
        // Consommables (fournitures non stockables : 02/12/2026) : frais d'achat au compte « Courses de Service » sous 618
        // (créé au premier numéro libre s'il n'existe pas) ; sans compte 618, le compte de fournitures du plus gros achat.
        boolean tousConsommables = achats.stream().allMatch(a -> a.getArticle() != null
            && a.getArticle().getType() == TypeArticle.CONSOMMABLE && StockService.suiviHorsComptabilite(a.getArticle()));
        if (tousConsommables) {
            if (compteRepository.existsByNumero(COMPTE_FRAIS_CONSOMMABLES_PARENT)) {
                frais.get(0).setCompteImputation(ComptesCreesALaDemande.parLibelle(compteRepository,
                    COMPTE_FRAIS_CONSOMMABLES_PARENT, LIBELLE_FRAIS_CONSOMMABLES));
                return;
            }
            CompteOHADA compte = achats.stream()
                .filter(a -> a.getCompteImputation() != null)
                .max(java.util.Comparator.comparing(LigneNoteFrais::montantHtTotal))
                .map(LigneNoteFrais::getCompteImputation)
                .map(c -> c.getParent() != null && c.getParent().isImputable() ? c.getParent() : c)
                .orElse(null);
            if (compte != null) {
                frais.get(0).setCompteImputation(compte);
                return;
            }
        }
        boolean contientProvision = achats.stream()
            .anyMatch(a -> a.getArticle() != null && a.getArticle().getType() == TypeArticle.PROVISION);
        frais.get(0).setCompteImputation(resoudreCompte(
            contientProvision ? COMPTE_FRAIS_ACHATS_MATIERES : COMPTE_FRAIS_ACHATS_MARCHANDISES));
    }

    // ---------------------------------------------------------------------
    // Pieces jointes (PDF / image)
    // ---------------------------------------------------------------------

    /**
     * Controles d'une piece jointe (presence, taille, format) : aussi appliques a l'avance par la copie en ligne d'un
     * serveur local, qui garde les fichiers d'une nouvelle note jusqu'a sa creation par le serveur local.
     */
    public static void verifierPieceJointe(MultipartFile fichier) {
        if (fichier == null || fichier.isEmpty()) {
            throw new IllegalArgumentException("Le fichier est vide ou absent");
        }
        if (fichier.getSize() > TAILLE_MAX_OCTETS) {
            throw new IllegalArgumentException("Le fichier depasse la taille maximale autorisee (20 Mo)");
        }
        String type = fichier.getContentType();
        if (type == null || !MIME_AUTORISES.contains(type.toLowerCase())) {
            throw new IllegalArgumentException(
                "Type de fichier non autorise. Formats acceptes : PDF, JPEG, PNG, WEBP, GIF");
        }
    }

    @PreAuthorize("hasAnyRole('DIRECTEUR', 'COMPTABLE', 'CAISSIER', 'DFIN', 'DA', 'RESP_RESTAURANT', 'RESP_CUISINE', 'RESP_BAR', 'ADMIN')")
    @Transactional
    public NoteFraisDetailResponse ajouterPieceJointe(Long id, MultipartFile fichier) {
        NoteFrais note = chargerVisible(id);

        verifierPieceJointe(fichier);
        String type = fichier.getContentType();

        String cheminStockage = storage.enregistrer("notes-frais/" + note.getId(), fichier);
        User auteur = currentUser.requireUser();

        String nomFichier = StringUtils.hasText(fichier.getOriginalFilename())
            ? fichier.getOriginalFilename() : "fichier";
        PieceJointe pj = PieceJointe.builder()
            .nomFichier(nomFichier)
            .typeMime(type)
            .taille(fichier.getSize())
            .cheminStockage(cheminStockage)
            .ajoutePar(auteur)
            .build();
        note.addPieceJointe(pj);
        note.addObservation(observation(note, auteur, note.getStatut(), "Piece jointe ajoutee : " + nomFichier));
        note = noteRepository.saveAndFlush(note);

        log.info("Piece jointe ajoutee [note={}, fichier={}, par={}]",
            note.getReference(), nomFichier, auteur.getEmail());
        return NoteFraisDetailResponse.from(note);
    }

    @PreAuthorize("hasAnyRole('DIRECTEUR', 'COMPTABLE', 'CAISSIER', 'DFIN', 'DA', 'RESP_RESTAURANT', 'RESP_CUISINE', 'RESP_BAR', 'ADMIN')")
    @Transactional(readOnly = true)
    public PieceJointeTelechargement telechargerPieceJointe(Long noteId, Long pieceId) {
        NoteFrais note = chargerVisible(noteId);
        PieceJointe pj = note.getPiecesJointes().stream()
            .filter(p -> p.getId().equals(pieceId))
            .findFirst()
            .orElseThrow(() -> RessourceIntrouvableException.of("PieceJointe", pieceId));
        Resource ressource = storage.charger(pj.getCheminStockage());
        return new PieceJointeTelechargement(ressource, pj.getNomFichier(), pj.getTypeMime());
    }

    /** Enveloppe le contenu d'une piece jointe pour le controleur (flux + metadonnees HTTP). */
    public record PieceJointeTelechargement(Resource ressource, String nomFichier, String typeMime) {}

    @PreAuthorize("hasAnyRole('DIRECTEUR', 'COMPTABLE', 'CAISSIER', 'DFIN', 'DA', 'RESP_RESTAURANT', 'RESP_CUISINE', 'RESP_BAR', 'ADMIN')")
    @Transactional
    public NoteFraisDetailResponse supprimerPieceJointe(Long noteId, Long pieceId) {
        NoteFrais note = charger(noteId);
        PieceJointe pj = note.getPiecesJointes().stream()
            .filter(p -> p.getId().equals(pieceId))
            .findFirst()
            .orElseThrow(() -> RessourceIntrouvableException.of("PieceJointe", pieceId));

        // Seul le createur de la note, l'auteur de l'ajout ou un ADMIN peut supprimer.
        Long courant = currentUser.requireUserId();
        var authorities = currentUser.requirePrincipal().getAuthorities();
        boolean admin = authorities.stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        boolean createurNote = note.getCreateur() != null && note.getCreateur().getId().equals(courant);
        boolean auteurAjout = pj.getAjoutePar() != null && pj.getAjoutePar().getId().equals(courant);
        if (!admin && !createurNote && !auteurAjout) {
            throw new TransitionInvalideException(
                "Seul le createur de la note, l'auteur de l'ajout ou un administrateur peut supprimer cette piece jointe");
        }

        note.getPiecesJointes().remove(pj);
        storage.supprimer(pj.getCheminStockage());

        log.info("Piece jointe supprimee [note={}, fichier={}]", note.getReference(), pj.getNomFichier());
        return NoteFraisDetailResponse.from(note);
    }

    /** Charge la note et verifie sa visibilite pour l'utilisateur courant (anti-IDOR). */
    private NoteFrais chargerVisible(Long id) {
        NoteFrais note = charger(id);
        if (!estVisiblePourUtilisateur(note)) {
            throw RessourceIntrouvableException.of("NoteFrais", id);
        }
        return note;
    }

    // ---------------------------------------------------------------------
    // Transitions de workflow
    // ---------------------------------------------------------------------

    /** Le createur soumet sa note au DFIN (BROUILLON|REJETEE_DA -> SOUMISE). */
    @PreAuthorize("hasAnyRole('COMPTABLE', 'CAISSIER', 'RESP_RESTAURANT', 'RESP_CUISINE', 'RESP_BAR', 'ADMIN')")
    @Transactional
    public NoteFraisDetailResponse soumettre(Long id, ActionWorkflowRequest action) {
        NoteFrais note = charger(id);
        if (note.getSens() == SensTransaction.ENCAISSEMENT) {
            throw new TransitionInvalideException(
                "Une note d'encaissement ne suit pas le circuit " + libelle(RoleType.DFIN) + "/" + libelle(RoleType.DA) + " : utilisez l'action "
                    + "\"encaisser\" pour l'executer directement");
        }
        if (note.getStatut() != StatutNote.BROUILLON && note.getStatut() != StatutNote.REJETEE_DA) {
            throw new TransitionInvalideException(
                "Seule une note en BROUILLON ou REJETEE_DA peut etre soumise (etat actuel : "
                    + note.getStatut() + ")");
        }
        exigerCreateur(note);
        ControleBudgetaireResponse controle = appliquerControleBudgetaire(note);
        tracerControleBudgetaire(note, controle);
        NoteFraisDetailResponse reponse = appliquer(note, StatutNote.SOUMISE, action, "Soumission");
        notificationService.notifierRole(RoleType.DFIN, TypeNotification.NOTE_SOUMISE,
            "Note à vérifier", note.getReference() + " — " + note.getObjet() + mentionService(note) + mentionHorsBudget(controle),
            "/notes-frais/" + note.getId(), note);
        notifierComptableNoteLogistique(note);
        return reponse;
    }

    /** Le DFIN verifie la conformite (SOUMISE -> VERIFIEE_DFIN). */
    @PreAuthorize("hasRole('DFIN')")
    @Transactional
    public NoteFraisDetailResponse verifier(Long id, ActionWorkflowRequest action) {
        NoteFrais note = charger(id);
        exigerEtat(note, StatutNote.SOUMISE, "verifier");
        ControleBudgetaireResponse controle = appliquerControleBudgetaire(note);
        NoteFraisDetailResponse reponse = appliquer(note, StatutNote.VERIFIEE_DFIN, action, "Verifiee");
        notificationService.notifierRole(RoleType.DA, TypeNotification.NOTE_VERIFIEE,
            "Note à valider", note.getReference() + " — " + note.getObjet() + mentionService(note) + mentionHorsBudget(controle),
            "/notes-frais/" + note.getId(), note);
        notifierCreateur(note, TypeNotification.NOTE_VERIFIEE, "Note vérifiée par le " + libelle(RoleType.DFIN),
            "envoyée au " + libelle(RoleType.DA) + " pour validation");
        return reponse;
    }

    /** Le DA valide la note (VERIFIEE_DFIN -> VALIDEE_DA). */
    @PreAuthorize("hasRole('DA')")
    @Transactional
    public NoteFraisDetailResponse valider(Long id, ActionWorkflowRequest action) {
        NoteFrais note = charger(id);
        exigerEtat(note, StatutNote.VERIFIEE_DFIN, "valider");
        // Controle refait a la validation : le budget a pu etre consomme par d'autres notes depuis la soumission.
        ControleBudgetaireResponse controle = appliquerControleBudgetaire(note);
        // Etapes de l'historique sans role : la fonction de l'auteur s'affiche devant son nom (voir ObservationResponse).
        String libelle = "Validee";
        if (controle.justificationRequise()) {
            if (action == null || !StringUtils.hasText(action.commentaire())) {
                throw new IllegalArgumentException("Cette note n'est pas couverte par le budget (" + resumeControle(controle)
                    + ") : motivez votre validation dans le champ Observation.");
            }
            libelle = "Validee hors budget";
        }
        NoteFraisDetailResponse reponse = appliquer(note, StatutNote.VALIDEE_DA, action, libelle);
        notificationService.notifierRole(RoleType.DFIN, TypeNotification.NOTE_VALIDEE,
            "Note validée par " + libelle(RoleType.DA), note.getReference() + " — " + note.getObjet() + " (prête à transmettre)",
            "/notes-frais/" + note.getId(), note);
        notifierCreateur(note, TypeNotification.NOTE_VALIDEE, "Note validée par le " + libelle(RoleType.DA),
            "le " + libelle(RoleType.DFIN) + " la transmettra à la trésorerie");
        if (controle.justificationRequise()) {
            notifierDepassement(note, controle);
        }
        return reponse;
    }

    /**
     * Le DA vient de valider une depense que le budget ne couvre pas (depassement du disponible, compte hors budget,
     * aucun budget en execution) : le DFIN, qui tient le budget, en est prevenu avec le detail du controle et un lien
     * vers le budget concerne (a reviser au besoin). La depense est desormais engagee.
     */
    private void notifierDepassement(NoteFrais note, ControleBudgetaireResponse controle) {
        String titre = switch (controle.statut()) {
            case DEPASSEMENT -> "Dépassement budgétaire";
            case SANS_BUDGET -> "Dépense validée sans budget";
            default -> "Dépense hors budget validée";
        };
        List<String> details = controle.lignes().stream()
            .filter(l -> l.statut().exigeJustification())
            .map(l -> l.message())
            .toList();
        String detail = details.isEmpty() ? resumeControle(controle) : details.get(0);
        String message = note.getReference() + " — " + note.getObjet() + mentionService(note) + ", validée par le "
            + libelle(RoleType.DA) + " : " + detail
            + (details.size() > 1 ? " (et " + (details.size() - 1) + " autre(s) ligne(s) non couverte(s))" : "");
        notificationService.notifierBudget(List.of(RoleType.DFIN), null, currentUser.requireUser(),
            TypeNotification.BUDGET_DEPASSE, titre, message, note.getBudget());
    }

    /** Le DA rejette la note ; un motif est obligatoire (VERIFIEE_DFIN -> REJETEE_DA). */
    @PreAuthorize("hasRole('DA')")
    @Transactional
    public NoteFraisDetailResponse rejeter(Long id, ActionWorkflowRequest action) {
        NoteFrais note = charger(id);
        exigerEtat(note, StatutNote.VERIFIEE_DFIN, "rejeter");
        if (!StringUtils.hasText(action.commentaire())) {
            throw new IllegalArgumentException("Un motif de rejet est obligatoire");
        }
        NoteFraisDetailResponse reponse = appliquer(note, StatutNote.REJETEE_DA, action, "Rejetee");
        notificationService.notifierUtilisateur(note.getCreateur(), TypeNotification.NOTE_REJETEE,
            "Note rejetée", note.getReference() + " — " + action.commentaire(),
            "/notes-frais/" + note.getId(), note);
        return reponse;
    }

    /** Le DFIN transmet la note validee a la caisse (VALIDEE_DA -> TRANSMISE_CAISSE). */
    @PreAuthorize("hasRole('DFIN')")
    @Transactional
    public NoteFraisDetailResponse transmettre(Long id, ActionWorkflowRequest action) {
        NoteFrais note = charger(id);
        exigerEtat(note, StatutNote.VALIDEE_DA, "transmettre a la caisse");
        // Gel du taux d'engagement : la note part en tresorerie a la valeur du
        // jour ou l'entreprise s'engage. L'ecart avec le taux du reglement sera
        // constate en 656/756 par EcartChangeService, au lieu d'etre absorbe
        // silencieusement par le compte de charge.
        if (note.getDevise() != null && note.getDevise() != ConversionDeviseService.DEVISE_BASE
            && note.getTauxEngagement() == null) {
            note.setTauxEngagement(conversionDevise.tauxCourant());
        }
        NoteFraisDetailResponse reponse = appliquer(note, StatutNote.TRANSMISE_CAISSE, action, "Transmise a la caisse");
        notificationService.notifierRole(RoleType.CAISSIER, TypeNotification.NOTE_TRANSMISE,
            "Note à payer", note.getReference() + " — " + note.getObjet(),
            "/notes-frais/" + note.getId(), note);
        notifierCreateur(note, TypeNotification.NOTE_TRANSMISE, "Note transmise à la trésorerie",
            "en attente de paiement");
        return reponse;
    }

    /**
     * Le DA definit (ou ajuste) la priorite de paiement sur une note validee
     * ou deja transmise a la caisse (reajustement en cours de traitement).
     * N'altere pas l'etat du workflow.
     */
    @PreAuthorize("hasRole('DA')")
    @Transactional
    public NoteFraisDetailResponse definirPriorite(Long id, PrioriteRequest req) {
        NoteFrais note = charger(id);
        if (note.getStatut() != StatutNote.VALIDEE_DA
                && note.getStatut() != StatutNote.TRANSMISE_CAISSE) {
            throw new TransitionInvalideException(
                "La priorite ne peut etre definie que sur une note VALIDEE_DA ou TRANSMISE_CAISSE (etat actuel : "
                    + note.getStatut() + ")");
        }

        PrioriteNote priorite = req.priorite();
        note.setPriorite(priorite);

        User auteur = currentUser.requireUser();
        String libelle = "Priorite definie : " + priorite;
        String trace = StringUtils.hasText(req.commentaire())
            ? libelle + " - " + req.commentaire() : libelle;
        note.addObservation(observation(note, auteur, note.getStatut(), trace));

        log.info("Note {} : priorite definie a {} (par {})",
            note.getReference(), priorite, auteur.getEmail());
        return NoteFraisDetailResponse.from(note);
    }

    /**
     * Le DA ajoute une observation libre sur une note validee, sans changer d'etat.
     * Permet de completer le dossier apres avoir defini la priorite.
     */
    @PreAuthorize("hasRole('DA')")
    @Transactional
    public NoteFraisDetailResponse ajouterObservation(Long id, ActionWorkflowRequest action) {
        NoteFrais note = charger(id);
        exigerEtat(note, StatutNote.VALIDEE_DA, "ajouter une observation");
        if (action == null || !StringUtils.hasText(action.commentaire())) {
            throw new IllegalArgumentException("L'observation ne peut pas etre vide");
        }
        User auteur = currentUser.requireUser();
        note.addObservation(observation(note, auteur, note.getStatut(), action.commentaire()));

        log.info("Note {} : observation ajoutee (par {})",
            note.getReference(), auteur.getEmail());
        return NoteFraisDetailResponse.from(note);
    }

    /** Annulation par le createur ou le DFIN (etats non terminaux -> ANNULEE). */
    @PreAuthorize("hasAnyRole('DIRECTEUR', 'COMPTABLE', 'CAISSIER', 'DFIN', 'RESP_RESTAURANT', 'RESP_CUISINE', 'RESP_BAR', 'LOGISTIQUE', 'RESP_DRH', 'ADMIN')")
    @Transactional
    public NoteFraisDetailResponse annuler(Long id, ActionWorkflowRequest action) {
        NoteFrais note = charger(id);
        if (!ANNULABLES.contains(note.getStatut())) {
            throw new TransitionInvalideException(
                "Une note " + note.getStatut() + " ne peut plus etre annulee");
        }
        // DIRECTEUR/CAISSIER/roles du restaurant : seulement leurs propres notes.
        // DFIN/ADMIN : toutes les notes.
        var authorities = currentUser.requirePrincipal().getAuthorities();
        boolean estDfinOuAdmin = authorities.stream()
            .anyMatch(a -> "ROLE_DFIN".equals(a.getAuthority())
                        || "ROLE_ADMIN".equals(a.getAuthority()));
        // Le comptable peut aussi annuler une note créée par la logistique (demande d'achat de marchandises, 29/11/2026) ;
        // c'est toujours le DFIN qui la vérifie pour l'envoyer au DA.
        boolean comptableSurNoteLogistique = authorities.stream().anyMatch(a -> "ROLE_COMPTABLE".equals(a.getAuthority()))
            && note.getCreateur() != null
            && note.getCreateur().getRoles().stream().anyMatch(r -> r.getNom() == RoleType.LOGISTIQUE);
        if (!estDfinOuAdmin && !comptableSurNoteLogistique) {
            exigerCreateur(note);
        }
        NoteFraisDetailResponse reponse = appliquer(note, StatutNote.ANNULEE, action, "Annulation de la note");
        // Note de reglement de camions minerais : les camions et frais
        // rattaches redeviennent disponibles pour une nouvelle demande —
        // voir MineraiService.listerARegler/listerChargesARegler, qui les
        // exclurait sinon indefiniment.
        List<CamionMinerai> camionsLies = camionRepository.findByNoteFraisReglementId(note.getId());
        if (!camionsLies.isEmpty()) {
            camionsLies.forEach(c -> c.setNoteFraisReglement(null));
            camionRepository.saveAll(camionsLies);
        }
        List<ChargeCamionMinerai> chargesLiees = chargeRepository.findByNoteFraisReglementId(note.getId());
        if (!chargesLiees.isEmpty()) {
            chargesLiees.forEach(c -> c.setNoteFraisReglement(null));
            chargeRepository.saveAll(chargesLiees);
        }
        // Note de paie : les bulletins redeviennent disponibles pour une nouvelle note (ou une
        // réouverture du mois) — voir PaieNoteService.
        if (note.getCategorie() == CategorieNote.PAIE) {
            List<BulletinPaie> bulletins = bulletinPaieRepository.findByNoteFraisPaieId(note.getId());
            bulletins.forEach(b -> b.setNoteFraisPaie(null));
            bulletinPaieRepository.saveAll(bulletins);
        }
        // Pas d'auto-notification : si le createur annule lui-meme sa note,
        // il n'a pas besoin d'etre informe de sa propre action.
        boolean annuleeParAutrui = note.getCreateur() != null
            && !note.getCreateur().getId().equals(currentUser.requireUserId());
        if (annuleeParAutrui) {
            notificationService.notifierUtilisateur(note.getCreateur(), TypeNotification.NOTE_ANNULEE,
                "Note annulée", note.getReference() + " — " + note.getObjet(),
                "/notes-frais/" + note.getId(), note);
        }
        return reponse;
    }

    // ---------------------------------------------------------------------
    // Controle budgetaire
    // ---------------------------------------------------------------------

    /** Le createur precise (ou corrige) la justification budgetaire d'une note pas encore soumise. */
    @PreAuthorize("hasAnyRole('COMPTABLE', 'CAISSIER', 'RESP_RESTAURANT', 'RESP_CUISINE', 'RESP_BAR', 'ADMIN')")
    @Transactional
    public NoteFraisDetailResponse definirJustificationBudget(Long id, String justification) {
        NoteFrais note = charger(id);
        if (note.getStatut() != StatutNote.BROUILLON && note.getStatut() != StatutNote.REJETEE_DA) {
            throw new TransitionInvalideException(
                "La justification budgetaire se modifie avant la soumission (note en brouillon ou rejetee).");
        }
        exigerCreateur(note);
        note.setJustificationBudget(StringUtils.hasText(justification) ? justification.trim() : null);
        return NoteFraisDetailResponse.from(noteRepository.saveAndFlush(note));
    }

    /**
     * Rattache une note de decaissement a un service budgetaire, ou l'en detache : le createur tant que la note n'est
     * pas soumise (brouillon, ou rejetee par le DA), le DFIN pendant sa verification (note SOUMISE). Le changement est
     * trace dans l'historique ; le controle budgetaire d'une note soumise est refait sur l'enveloppe du nouveau service.
     */
    @PreAuthorize("hasAnyRole('COMPTABLE', 'CAISSIER', 'RESP_RESTAURANT', 'RESP_CUISINE', 'RESP_BAR', 'DFIN', 'ADMIN')")
    @Transactional
    public NoteFraisDetailResponse modifierService(Long id, Long serviceId) {
        NoteFrais note = charger(id);
        if (note.getSens() != SensTransaction.DECAISSEMENT) {
            throw new TransitionInvalideException("Une note d'encaissement ne se rattache pas à un service : seules les dépenses se suivent par service.");
        }
        StatutNote statut = note.getStatut();
        if (statut == StatutNote.SOUMISE) {
            if (!aLeRole("ROLE_DFIN")) {
                throw new TransitionInvalideException("Pendant la vérification de la note, seul le " + libelle(RoleType.DFIN)
                    + " en change le service.");
            }
        } else if (statut == StatutNote.BROUILLON || statut == StatutNote.REJETEE_DA) {
            exigerCreateur(note);
        } else {
            throw new TransitionInvalideException("Le service d'une note se choisit avant sa vérification : par son créateur "
                + "(note en brouillon ou rejetée), ou par le " + libelle(RoleType.DFIN) + " pendant la vérification.");
        }
        ServiceBudgetaire ancien = note.getService();
        ServiceBudgetaire nouveau = resoudreService(serviceId, ancien);
        if (java.util.Objects.equals(ancien == null ? null : ancien.getId(), nouveau == null ? null : nouveau.getId())) {
            return NoteFraisDetailResponse.from(note);
        }
        User auteur = currentUser.requireUser();
        note.setService(nouveau);
        note.addObservation(observation(note, auteur, statut, "Service budgétaire : "
            + (ancien == null ? "aucun" : ancien.getNom()) + " → " + (nouveau == null ? "aucun" : nouveau.getNom())));
        if (statut == StatutNote.SOUMISE) {
            appliquerControleBudgetaire(note);
        }
        note = noteRepository.saveAndFlush(note);
        log.info("Note {} : service budgetaire {} -> {} (par {})", note.getReference(),
            ancien == null ? "aucun" : ancien.getNom(), nouveau == null ? "aucun" : nouveau.getNom(), auteur.getEmail());
        return NoteFraisDetailResponse.from(note);
    }

    /** Budgets secondaires (projets...) en exécution ce mois-ci, proposés à la saisie d'une note de dépense (V162). */
    @Transactional(readOnly = true)
    public List<ControleBudgetaireService.BudgetSecondaireDisponible> budgetsSecondaires() {
        return controleBudgetaire.budgetsSecondairesDisponibles(LocalDate.now());
    }

    /** Controle d'une note en cours de saisie (ecran de creation / modification). */
    @Transactional(readOnly = true)
    public ControleBudgetaireResponse controleBudgetaire(ControleBudgetaireRequest req) {
        return controleBudgetaire.controler(req);
    }

    /** Controle a jour d'une note enregistree (meme regle de visibilite que sa consultation). */
    @Transactional(readOnly = true)
    public ControleBudgetaireResponse controleBudgetaireNote(Long id) {
        NoteFrais note = noteRepository.findWithDetailsById(id)
            .orElseThrow(() -> RessourceIntrouvableException.of("NoteFrais", id));
        if (!estVisiblePourUtilisateur(note)) {
            throw RessourceIntrouvableException.of("NoteFrais", id);
        }
        return controleBudgetaire.controlerNote(note);
    }

    /**
     * Releve le controle budgetaire de la note (statut, budget de reference). Il ne bloque jamais : une depense non
     * couverte par le budget (hors budget, depassement, aucun budget en execution) suit le circuit normal, signalee
     * « hors budget » au DFIN puis au DA ; c'est le DA qui decide et qui doit motiver sa validation (voir {@link #valider}).
     * Le demandeur peut ajouter une justification, facultative.
     */
    private ControleBudgetaireResponse appliquerControleBudgetaire(NoteFrais note) {
        ControleBudgetaireResponse controle = controleBudgetaire.controlerNote(note);
        note.setStatutBudget(controle.statut());
        note.setBudget(controle.budgetId() == null ? null : budgetRepository.getReferenceById(controle.budgetId()));
        return controle;
    }

    /** Notes encore en cours : leur contrôle budgétaire suit le budget en exécution. */
    private static final java.util.EnumSet<StatutNote> STATUTS_EN_COURS = java.util.EnumSet.of(StatutNote.BROUILLON,
        StatutNote.SOUMISE, StatutNote.VERIFIEE_DFIN, StatutNote.VALIDEE_DA, StatutNote.REJETEE_DA, StatutNote.TRANSMISE_CAISSE);

    /**
     * Révision budgétaire (02/12/2026) : quand un budget passe en exécution, les notes de dépense encore en cours
     * (pas payées ni annulées) de sa période sont recontrôlées : budget de rattachement, statut (conforme, hors budget...)
     * et service déduit des comptes si la note n'en a pas. Une note payée garde le contrôle de son paiement.
     */
    @org.springframework.context.event.EventListener
    @Transactional
    public void recontrolerApresMiseEnExecution(BudgetMisEnExecution evenement) {
        Budget budget = budgetRepository.findById(evenement.budgetId()).orElse(null);
        if (budget == null) {
            return;
        }
        int recontrolees = 0;
        for (StatutNote statut : STATUTS_EN_COURS) {
            for (NoteFrais note : noteRepository.findByStatut(statut)) {
                if (note.getSens() != SensTransaction.DECAISSEMENT || note.getDateCreation() == null) {
                    continue;
                }
                LocalDate date = LocalDate.ofInstant(note.getDateCreation(), java.time.ZoneId.systemDefault());
                boolean liee = note.getBudget() != null && (note.getBudget().getId().equals(evenement.budgetId())
                    || note.getBudget().getId().equals(evenement.remplaceId()));
                boolean surLaPeriode = date.getYear() == budget.getExercice() && budget.couvreMois(date.getMonthValue());
                boolean secondaireConcerne = note.getBudgetSecondaire() == null
                    ? !budget.estSecondaire()
                    : budget.estSecondaire() && note.getBudgetSecondaire().racineId().equals(budget.racineId());
                if (!liee && !(surLaPeriode && secondaireConcerne)) {
                    continue;
                }
                rattacherServiceDeduit(note);
                appliquerControleBudgetaire(note);
                noteRepository.save(note);
                recontrolees++;
            }
        }
        log.info("Budget {} en exécution : {} note(s) de frais en cours recontrôlée(s)", budget.getReference(), recontrolees);
    }

    /** Trace dans l'historique une soumission hors budget, avec la justification du demandeur si elle existe. */
    private void tracerControleBudgetaire(NoteFrais note, ControleBudgetaireResponse controle) {
        if (!controle.justificationRequise()) {
            return;
        }
        String justification = StringUtils.hasText(note.getJustificationBudget())
            ? "justification du demandeur : " + note.getJustificationBudget().strip()
            : "sans justification du demandeur";
        note.addObservation(observation(note, currentUser.requireUser(), note.getStatut(),
            "Contrôle budgétaire : " + resumeControle(controle) + " — " + justification));
    }

    /** Service de la note dans les notifications (« · service Restaurant »), vide sans service. */
    private static String mentionService(NoteFrais note) {
        return note.getService() == null ? "" : " · service " + note.getService().getNom();
    }

    /** Mention ajoutee aux notifications d'une note non couverte par le budget, pour que le DFIN et le DA le voient d'emblee. */
    private static String mentionHorsBudget(ControleBudgetaireResponse controle) {
        return controle != null && controle.justificationRequise() ? " (hors budget)" : "";
    }

    /** « ligne 1 (6042) : dépassement ; ligne 2 (6328) : hors budget » — lignes non conformes seulement. */
    static String resumeControle(ControleBudgetaireResponse controle) {
        List<String> parties = new java.util.ArrayList<>();
        for (ControleBudgetaireResponse.LigneControle l : controle.lignes()) {
            if (!l.statut().exigeJustification()) {
                continue;
            }
            String motif = switch (l.statut()) {
                case DEPASSEMENT -> "dépasse le disponible";
                case HORS_BUDGET -> "hors budget";
                case SANS_BUDGET -> "aucun budget en exécution pour " + controle.exercice();
                default -> l.statut().name();
            };
            parties.add("ligne " + (l.index() + 1) + " (" + l.compteNumero() + ") : " + motif);
        }
        return String.join(" ; ", parties);
    }

    // ---------------------------------------------------------------------
    // Helpers internes
    // ---------------------------------------------------------------------

    private NoteFraisDetailResponse appliquer(NoteFrais note, StatutNote cible,
                                              ActionWorkflowRequest action, String libelle) {
        User auteur = currentUser.requireUser();
        StatutNote precedent = note.getStatut();
        note.setStatut(cible);

        String commentaire = action == null ? null : action.commentaire();
        String trace = StringUtils.hasText(commentaire) ? libelle + " : " + commentaire : libelle;
        note.addObservation(observation(note, auteur, cible, trace));
        note = noteRepository.saveAndFlush(note);

        log.info("Note {} : {} -> {} (par {})",
            note.getReference(), precedent, cible, auteur.getEmail());
        return NoteFraisDetailResponse.from(note);
    }

    private NoteFrais charger(Long id) {
        return noteRepository.findWithDetailsById(id)
            .orElseThrow(() -> RessourceIntrouvableException.of("NoteFrais", id));
    }

    /** Décaissement : le compte choisi doit pouvoir être débité en contrepartie de la trésorerie. */
    private static void exigerContrepartieDecaissement(SensTransaction sens, CompteOHADA compte) {
        if (sens == SensTransaction.DECAISSEMENT && compte != null && !ContrepartieTresorerie.decaissementAdmis(compte.getNumero())) {
            throw new IllegalArgumentException(ContrepartieTresorerie.messageRefus(compte.getNumero()));
        }
    }

    private CompteOHADA resoudreCompte(String numero) {
        if (!StringUtils.hasText(numero)) {
            return null;
        }
        return compteRepository.findByNumero(numero)
            .orElseThrow(() -> RessourceIntrouvableException.of("CompteOHADA", numero));
    }

    /**
     * Retrouve un article de marchandise existant par son nom, ou le crée à
     * la volée : l'achat d'une marchandise ne nécessite plus de passer par
     * l'écran Logistique au préalable. Ses comptes par défaut (stock
     * {@value #COMPTE_STOCK_PAR_DEFAUT}, variation
     * {@value #COMPTE_VARIATION_PAR_DEFAUT}, achat
     * {@value #COMPTE_ACHAT_PAR_DEFAUT}) restent modifiables ensuite depuis
     * la fiche article, au même titre qu'un article créé normalement.
     */
    private Article trouverOuCreerArticle(String nom) {
        String libelle = nom.trim();
        return articleRepository.findFirstByLibelleIgnoreCaseAndType(libelle, TypeArticle.MARCHANDISE)
            .orElseGet(() -> articleRepository.save(Article.builder()
                .code(genererCodeArticle(libelle))
                .libelle(libelle)
                .type(TypeArticle.MARCHANDISE)
                .compteStock(resoudreCompte(COMPTE_STOCK_PAR_DEFAUT))
                .compteCharge(resoudreCompte(COMPTE_VARIATION_PAR_DEFAUT))
                .compteAchat(resoudreCompte(COMPTE_ACHAT_PAR_DEFAUT))
                .soumisTva(true)
                .stockMin(java.math.BigDecimal.ZERO)
                .actif(true)
                .build()));
    }

    private String genererCodeArticle(String libelle) {
        String base = libelle.toUpperCase()
            .replaceAll("[^A-Z0-9]+", "-")
            .replaceAll("(^-|-$)", "");
        if (base.isBlank()) {
            base = "ART";
        }
        if (base.length() > 30) {
            base = base.substring(0, 30);
        }
        String code = base;
        int suffixe = 2;
        while (articleRepository.existsByCode(code)) {
            code = base + "-" + suffixe++;
        }
        return code;
    }

    private void exigerEtat(NoteFrais note, StatutNote attendu, String operation) {
        if (note.getStatut() != attendu) {
            throw new TransitionInvalideException(
                "Impossible de " + operation + " : la note doit etre " + attendu
                    + " (etat actuel : " + note.getStatut() + ")");
        }
    }

    private void exigerCreateur(NoteFrais note) {
        Long courant = currentUser.requireUserId();
        if (note.getCreateur() == null || !note.getCreateur().getId().equals(courant)) {
            throw new TransitionInvalideException(
                "Seul le createur de la note peut effectuer cette action");
        }
    }

    /**
     * Note de depense sans service choisi : rattachee au service qui budgete ses comptes dans le budget en execution
     * (voir {@link ControleBudgetaireService#serviceDeduit}), pour que la depense se suive sur l'enveloppe de ce service.
     * Un service choisi par le demandeur n'est jamais remplace.
     */
    private void rattacherServiceDeduit(NoteFrais note) {
        if (note.getSens() != SensTransaction.DECAISSEMENT || note.getService() != null) {
            return;
        }
        LocalDate date = note.getDateCreation() == null ? LocalDate.now()
            : LocalDate.ofInstant(note.getDateCreation(), java.time.ZoneId.systemDefault());
        controleBudgetaire.serviceDeduit(note, date).ifPresent(note::setService);
    }

    /**
     * Service choisi pour une depense : null si aucun ; le service actuel de la note est garde meme s'il a ete desactive
     * depuis ; un autre service doit etre actif.
     */
    /**
     * Budget secondaire choisi pour une dépense (V162) : null = budget principal. Le budget actuel de la note est gardé
     * tel quel ; un autre doit être un budget secondaire en exécution sur le mois en cours.
     */
    /**
     * Dépense déclarée hors budget par le demandeur (V163) : sur aucun budget, avec une justification obligatoire ; le DA
     * devra motiver sa validation (contrôle HORS_BUDGET, voir {@link #valider}).
     */
    /**
     * Budget de la dépense déduit de ses comptes (27/11/2026) : le demandeur ne choisit plus de budget. Une note dont un
     * compte est budgété par un budget secondaire en exécution ce mois-ci (budget d'un projet : comptes « Projet — … »)
     * est rattachée à ce budget (le plus ancien s'il y en a plusieurs) ; sinon elle relève du budget principal. Un compte
     * qu'aucun budget ne prévoit fait ensuite passer la note hors budget ({@link #detecterHorsBudget}).
     */
    private void deduireBudgetSecondaire(NoteFrais note) {
        if (note.getSens() != SensTransaction.DECAISSEMENT || note.isHorsBudget() || note.getBudgetSecondaire() != null) {
            return;
        }
        java.util.Set<String> comptes = new java.util.HashSet<>();
        note.getLignes().forEach(l -> {
            if (l.getCompteImputation() != null) comptes.add(l.getCompteImputation().getNumero());
        });
        if (comptes.isEmpty()) {
            return;
        }
        controleBudgetaire.budgetSecondaireDeduit(comptes, LocalDate.now())
            .ifPresent(b -> note.setBudgetSecondaire(resoudreBudgetSecondaire(b.racineId(), null)));
    }

    /**
     * Hors budget automatique : une ligne sur un compte que le budget de la note (principal, ou son budget secondaire) ne
     * prévoit pas fait passer la note hors budget, avec les mêmes exigences qu'un choix du demandeur.
     */
    private void detecterHorsBudget(NoteFrais note) {
        if (note.getSens() != SensTransaction.DECAISSEMENT || note.isHorsBudget()) {
            return;
        }
        ControleBudgetaireResponse controle = controleBudgetaire.controlerNote(note);
        // Seules comptent les lignes dont le compte est choisi : une ligne sans compte (imputée au compte de repli) attend
        // l'imputation du DFIN à sa vérification.
        List<LigneNoteFrais> lignes = note.getLignes();
        boolean compteNonBudgete = controle.lignes().stream()
            .anyMatch(l -> l.statut() == com.mbsc.finapp.domain.enums.StatutControleBudget.HORS_BUDGET
                && l.index() >= 0 && l.index() < lignes.size() && lignes.get(l.index()).getCompteImputation() != null);
        if (compteNonBudgete) {
            if (!StringUtils.hasText(note.getJustificationBudget())) {
                throw new IllegalArgumentException("Un compte de la note n'est pas prévu au budget : la note passe hors budget. "
                    + "Indiquez pourquoi dans la justification budgétaire.");
            }
            appliquerHorsBudget(note, true);
        }
    }

    private void appliquerHorsBudget(NoteFrais note, boolean horsBudget) {
        note.setHorsBudget(horsBudget);
        if (!horsBudget) {
            return;
        }
        note.setBudgetSecondaire(null);
        if (!StringUtils.hasText(note.getJustificationBudget())) {
            throw new IllegalArgumentException("Dépense hors budget : indiquez pourquoi dans la justification budgétaire.");
        }
    }

    private com.mbsc.finapp.domain.Budget resoudreBudgetSecondaire(Long budgetId, com.mbsc.finapp.domain.Budget actuel) {
        if (budgetId == null) {
            return null;
        }
        if (actuel != null && (budgetId.equals(actuel.getId()) || budgetId.equals(actuel.racineId()))) {
            return actuel;
        }
        com.mbsc.finapp.domain.Budget b = budgetRepository.findById(budgetId)
            .orElseThrow(() -> RessourceIntrouvableException.of("Budget", budgetId));
        // La note garde la version initiale du budget : ses révisions successives (même projet) la retrouvent.
        while (b.getRevisionDe() != null) {
            b = b.getRevisionDe();
        }
        com.mbsc.finapp.domain.Budget racine = b;
        LocalDate aujourdhui = LocalDate.now();
        boolean enExecution = racine.estSecondaire() && budgetRepository
            .findByExerciceAndStatut(aujourdhui.getYear(), com.mbsc.finapp.domain.enums.StatutBudget.EN_EXECUTION).stream()
            .anyMatch(v -> v.estSecondaire() && racine.getId().equals(v.racineId()) && v.couvreMois(aujourdhui.getMonthValue()));
        if (!enExecution) {
            throw new IllegalArgumentException("Le budget " + racine.getReference() + " n'est pas un budget secondaire en "
                + "exécution ce mois-ci : choisissez-en un autre ou le budget principal.");
        }
        return racine;
    }

    private ServiceBudgetaire resoudreService(Long serviceId, ServiceBudgetaire actuel) {
        if (serviceId == null) {
            return null;
        }
        if (actuel != null && serviceId.equals(actuel.getId())) {
            return actuel;
        }
        ServiceBudgetaire s = serviceBudgetaireRepository.findById(serviceId)
            .orElseThrow(() -> RessourceIntrouvableException.of("ServiceBudgetaire", serviceId));
        if (!s.isActif()) {
            throw new IllegalArgumentException("Le service « " + s.getNom() + " » est désactivé : choisissez un service actif.");
        }
        return s;
    }

    private boolean aLeRole(String autorite) {
        return currentUser.requirePrincipal().getAuthorities().stream().anyMatch(a -> autorite.equals(a.getAuthority()));
    }

    private void exigerRoleCaissierOuAdmin() {
        boolean autorise = currentUser.requirePrincipal().getAuthorities().stream()
            .anyMatch(a -> "ROLE_CAISSIER".equals(a.getAuthority()) || "ROLE_ADMIN".equals(a.getAuthority()));
        if (!autorise) {
            throw new TransitionInvalideException(
                "Seul un caissier peut emettre une note d'encaissement");
        }
    }

    private ObservationNote observation(NoteFrais note, User auteur, StatutNote statut, String texte) {
        return ObservationNote.builder()
            .noteFrais(note)
            .auteur(auteur)
            .statutAuMoment(statut)
            .commentaire(texte)
            .build();
    }

    /** Nom d'affichage du role (personnalisable par l'ADMIN) pour les textes visibles par l'utilisateur. */
    /**
     * Le créateur d'une note, quelle qu'elle soit, est prévenu à chaque passage (29/11/2026) : vérifiée par le DFIN,
     * validée par le DA, transmise à la trésorerie, puis payée (caisse, banque, mobile money). Pas de notification de
     * sa propre action.
     */
    private void notifierCreateur(NoteFrais note, TypeNotification type, String titre, String etape) {
        if (note.getCreateur() == null || note.getCreateur().getId().equals(currentUser.requireUserId())) {
            return;
        }
        notificationService.notifierUtilisateur(note.getCreateur(), type, titre,
            note.getReference() + " — " + note.getObjet() + " : " + etape, "/notes-frais/" + note.getId(), note);
    }

    private String libelle(RoleType role) {
        return roleLibelleService.lister().get(role);
    }
}
