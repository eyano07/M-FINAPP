package com.mbsc.finapp.service.projet;

import com.mbsc.finapp.domain.User;
import com.mbsc.finapp.domain.enums.RoleType;
import com.mbsc.finapp.domain.enums.TypeNotification;
import com.mbsc.finapp.exception.RessourceIntrouvableException;
import com.mbsc.finapp.exception.TransitionInvalideException;
import com.mbsc.finapp.security.CurrentUserProvider;
import com.mbsc.finapp.service.ConversionDeviseService;
import com.mbsc.finapp.service.NotificationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * Projets (V167), côté logistique : le logisticien crée le projet et sa liste de besoins, l'envoie au comptable (qui en
 * tire le budget secondaire, voir {@link ProjetBudgetService}), puis tient la fiche de stock du projet : entrées par les
 * achats payés (automatiques, {@link ProjetStockService}), sorties, transferts entre projets, ajustements, affectation des
 * acquisitions. Cette fiche est SÉPARÉE du stock global : aucune variation de stock, aucune pièce comptable.
 */
@Service
@RequiredArgsConstructor
public class ProjetService {

    static final String LECTURE = "hasAnyRole('LOGISTIQUE', 'GEST_PATRIMOINE', 'COMPTABLE', 'DFIN', 'DA', 'DG', 'ADMIN')";
    static final String ECRITURE = "hasRole('LOGISTIQUE')";

    private final JdbcTemplate jdbc;
    private final CurrentUserProvider currentUser;
    private final NotificationService notifications;
    private final ConversionDeviseService conversion;

    // ---------------------------------------------------------------------
    // Vues
    // ---------------------------------------------------------------------

    public record Projet(Long id, String code, String nom, String description, String statut, String motifRetour,
                         Long budgetId, String budgetReference, String budgetStatut, String creePar, OffsetDateTime creeLe,
                         OffsetDateTime envoyeLe, OffsetDateTime budgeteLe, int nombreBesoins, BigDecimal prevuUsd,
                         BigDecimal payeUsd) { }

    public record Article(Long id, Long projetId, String designation, String unite, BigDecimal quantitePrevue,
                          BigDecimal prixEstimeUsd, String nature, String compteParent, Long compteId, String compteNumero,
                          String compteLibelle, BigDecimal entrees, BigDecimal sorties, BigDecimal solde, BigDecimal valeurUsd,
                          BigDecimal payeUsd, boolean amortissable,
                          /** Devise du prix saisi (USD ou CDF) et prix tel que saisi (V172). */
                          String devisePrix, BigDecimal prixSaisi) {
        /** Acquisition (bien durable) : pas de sortie ; elle revient au stock des projets à la fin du projet. */
        public boolean estAcquisition() {
            return "ACQUISITION".equals(nature);
        }
    }

    public record Mouvement(Long id, Long articleId, String designation, LocalDate date, String type, BigDecimal quantite,
                            BigDecimal montantUsd, Long noteId, String noteReference, String projetLie, String commentaire,
                            String auteur) { }

    public record Acquisition(Long id, String reference, String libelle, String compte, LocalDate dateAcquisition,
                              BigDecimal valeurUsd, String statut, Long projetId, String projetNom) { }

    public record NoteLiee(Long id, String reference, String objet, String statut, BigDecimal montantUsd) { }

    /** Dépenses du projet en USD : prévu (budget, sinon besoins), engagé (notes validées non payées), payé, reste. */
    public record Depenses(BigDecimal prevuBudget, BigDecimal prevuBesoins, BigDecimal engage, BigDecimal paye,
                           BigDecimal reste, List<NoteLiee> notes) { }

    public record Detail(Projet projet, List<Article> articles, List<Mouvement> mouvements, List<Acquisition> acquisitions,
                         Depenses depenses) { }

    /**
     * Compte « Projet — … » proposé dans une note de frais (V169) : lié à aucun projet, avec le prix unitaire et l'unité
     * du dernier besoin budgété sur ce compte, pour calculer le montant de la ligne d'après la quantité.
     */
    public record CompteProjet(String numero, String libelle, String unite, BigDecimal prixUnitaireUsd) { }

    // ---------------------------------------------------------------------
    // Requêtes
    // ---------------------------------------------------------------------

    public record ProjetRequest(@NotBlank @Size(max = 150) String nom, @Size(max = 1000) String description) { }

    public record BesoinRequest(@NotBlank @Size(max = 200) String designation, @Size(max = 30) String unite,
                                @NotNull @DecimalMin("0.001") BigDecimal quantite,
                                /** Prix unitaire estimé, dans la devise {@code devise} (USD par défaut). */
                                @NotNull @DecimalMin("0.00") BigDecimal prixEstimeUsd,
                                @NotNull @Pattern(regexp = "ACHAT|ACQUISITION") String nature,
                                /** USD ou CDF (prix saisi en francs, converti en dollars au taux du jour). */
                                @Pattern(regexp = "USD|CDF") String devise,
                                /** Besoin existant (03/12/2026 : modification par le comptable d'un projet budgété) ; null = nouveau. */
                                Long id) { }

    public record BesoinsRequest(@NotNull @Valid List<BesoinRequest> besoins) { }

    /**
     * SORTIE (utilisation sur le projet), AJUSTEMENT (+/- après comptage), RETOUR (au stock des projets : chantier fermé,
     * surplus). TRANSFERT direct vers un autre projet est refusé.
     */
    public record MouvementRequest(@NotNull Long articleId, @NotNull @Pattern(regexp = "SORTIE|AJUSTEMENT|RETOUR|TRANSFERT") String type,
                                   @NotNull BigDecimal quantite, Long projetCibleId, LocalDate date,
                                   @Size(max = 500) String commentaire) { }

    /** Projet qui reçoit ; quantité affectée (achat du stock commun : tout le solde si vide). */
    public record AffectationRequest(Long projetId, BigDecimal quantite) {
        public AffectationRequest(Long projetId) {
            this(projetId, null);
        }
    }

    private static final String SELECT_PROJET = """
        select p.*, b.reference as budget_reference,
               -- Étape du circuit : statut de la dernière version du budget (révisions comprises).
               (with recursive lignee as (
                    select r.id, r.statut from budgets r where r.id = p.budget_id
                    union all
                    select r2.id, r2.statut from budgets r2 join lignee on r2.revision_de_id = lignee.id)
                select statut from lignee order by id desc limit 1) as budget_statut,
               (select count(*) from projet_articles a where a.projet_id = p.id) as nb,
               (select coalesce(sum(a.quantite_prevue * a.prix_estime_usd), 0) from projet_articles a where a.projet_id = p.id) as prevu,
               (select coalesce(sum(m.montant_usd), 0) from projet_mouvements m join projet_articles a on a.id = m.article_id
                 where a.projet_id = p.id and m.type in ('ACHAT', 'RETOUR_FONDS', 'AFFECTATION', 'TRANSFERT_ENTREE', 'TRANSFERT_SORTIE', 'RETOUR_STOCK')) as paye
        from projets p left join budgets b on b.id = p.budget_id
        """;

    private static final RowMapper<Projet> PROJET = (rs, i) -> new Projet(rs.getLong("id"), rs.getString("code"),
        rs.getString("nom"), rs.getString("description"), rs.getString("statut"), rs.getString("motif_retour"),
        (Long) rs.getObject("budget_id"), rs.getString("budget_reference"), rs.getString("budget_statut"),
        rs.getString("cree_par"), rs.getObject("cree_le", OffsetDateTime.class), rs.getObject("envoye_le", OffsetDateTime.class),
        rs.getObject("budgete_le", OffsetDateTime.class), rs.getInt("nb"), rs.getBigDecimal("prevu"), rs.getBigDecimal("paye"));

    private static final String SELECT_ARTICLE = """
        select a.*, c.numero as compte_numero, c.libelle as compte_libelle,
               coalesce(sum(m.quantite) filter (where m.quantite > 0), 0) as entrees,
               coalesce(-sum(m.quantite) filter (where m.quantite < 0), 0) as sorties,
               coalesce(sum(m.quantite), 0) as solde,
               coalesce(sum(m.montant_usd), 0) as valeur,
               coalesce(sum(m.montant_usd) filter (where m.type in ('ACHAT', 'RETOUR_FONDS', 'AFFECTATION', 'TRANSFERT_ENTREE', 'TRANSFERT_SORTIE', 'RETOUR_STOCK')), 0) as paye,
               -- Acquisition amortie : un achat payé sur ce compte a créé une fiche d'immobilisation amortissable.
               exists (select 1 from projet_mouvements m2 join projet_articles a2 on a2.id = m2.article_id
                       join lignes_note_frais l on l.id = m2.ligne_note_id
                       where a2.compte_id = a.compte_id and m2.type = 'ACHAT' and l.amortissable) as amortissable
        from projet_articles a left join comptes_ohada c on c.id = a.compte_id
        left join projet_mouvements m on m.article_id = a.id
        """;

    private static final RowMapper<Article> ARTICLE = (rs, i) -> new Article(rs.getLong("id"), (Long) rs.getObject("projet_id"),
        rs.getString("designation"), rs.getString("unite"), rs.getBigDecimal("quantite_prevue"), rs.getBigDecimal("prix_estime_usd"),
        rs.getString("nature"), rs.getString("compte_parent"), (Long) rs.getObject("compte_id"), rs.getString("compte_numero"),
        rs.getString("compte_libelle"), rs.getBigDecimal("entrees"), rs.getBigDecimal("sorties"), rs.getBigDecimal("solde"),
        rs.getBigDecimal("valeur"), rs.getBigDecimal("paye"), rs.getBoolean("amortissable"),
        rs.getString("devise_prix"), rs.getBigDecimal("prix_saisi"));

    // ---------------------------------------------------------------------
    // Lecture
    // ---------------------------------------------------------------------

    @PreAuthorize(LECTURE)
    @Transactional(readOnly = true)
    public List<Projet> lister() {
        return jdbc.query(SELECT_PROJET + " order by p.cree_le desc", PROJET);
    }

    @PreAuthorize(LECTURE)
    @Transactional(readOnly = true)
    public Detail consulter(Long id) {
        Projet p = projet(id);
        return new Detail(p, articles(id), mouvements(id), acquisitions(id), depenses(p));
    }

    /** Achats sur un compte « Projet … » qui n'appartient à aucun projet (créé à la main) : à rattacher. */
    @PreAuthorize(LECTURE)
    @Transactional(readOnly = true)
    public List<Article> aAffecter() {
        return jdbc.query(SELECT_ARTICLE + " where a.projet_id is null group by a.id, c.numero, c.libelle order by a.id", ARTICLE);
    }

    /** Acquisitions (fiches d'immobilisation actives) : celles du projet, et celles qu'aucun projet n'a encore. */
    @PreAuthorize(LECTURE)
    @Transactional(readOnly = true)
    public List<Acquisition> acquisitionsAffectables() {
        return jdbc.query(SELECT_ACQUISITION + " where i.projet_id is null and i.statut = 'EN_SERVICE' order by i.date_acquisition desc",
            ACQUISITION);
    }

    /** Comptes « Projet … » imputables, pour la saisie des notes de frais (quantité, budget du projet présélectionné). */
    @Transactional(readOnly = true)
    public List<CompteProjet> comptesProjet() {
        return jdbc.query("""
            select c.numero, c.libelle,
                   (select a.unite from projet_articles a where a.compte_id = c.id and a.projet_id is not null
                     order by a.id desc limit 1) as unite,
                   (select a.prix_estime_usd from projet_articles a where a.compte_id = c.id and a.projet_id is not null
                     order by a.id desc limit 1) as prix
            from comptes_ohada c
            where c.imputable and c.actif and lower(trim(c.libelle)) like 'projet%'
            order by c.numero
            """, (rs, i) -> new CompteProjet(rs.getString("numero"), rs.getString("libelle"), rs.getString("unite"),
            rs.getBigDecimal("prix")));
    }

    // ---------------------------------------------------------------------
    // Projet et besoins (logistique)
    // ---------------------------------------------------------------------

    @PreAuthorize(ECRITURE)
    @Transactional
    public Projet creer(ProjetRequest r) {
        Long n = jdbc.queryForObject("select nextval('seq_projet')", Long.class);
        Long id = jdbc.queryForObject("""
            insert into projets (code, nom, description, cree_par) values (?, ?, ?, ?) returning id
            """, Long.class, "PRJ-%04d".formatted(n), r.nom().trim(), vide(r.description()), nom(currentUser.requireUser()));
        return projet(id);
    }

    @PreAuthorize(ECRITURE)
    @Transactional
    public Projet modifier(Long id, ProjetRequest r) {
        Projet p = projet(id);
        exigerBesoinsModifiables(p);
        jdbc.update("update projets set nom = ?, description = ? where id = ?", r.nom().trim(), vide(r.description()), id);
        return projet(id);
    }

    @PreAuthorize(ECRITURE)
    @Transactional
    public void supprimer(Long id) {
        Projet p = projet(id);
        if (!"BROUILLON".equals(p.statut()) && !"RETOURNE".equals(p.statut())) {
            throw new TransitionInvalideException("Seul un projet pas encore budgété se supprime.");
        }
        jdbc.update("delete from projets where id = ?", id);
    }

    /** Remplace la liste des besoins (projet en brouillon ou retourné par le comptable). */
    @PreAuthorize(ECRITURE)
    @Transactional
    public Detail enregistrerBesoins(Long id, BesoinsRequest r) {
        Projet p = projet(id);
        exigerBesoinsModifiables(p);
        remplacerBesoins(p, r);
        if ("ENVOYE".equals(p.statut())) {
            // Déjà chez le comptable, pas encore budgété : il est prévenu que la liste a changé.
            Projet maj = projet(id);
            String message = maj.code() + " — " + maj.nom() + " : liste de besoins modifiée par la logistique ("
                + maj.nombreBesoins() + " besoin(s), " + maj.prevuUsd().setScale(2, RoundingMode.HALF_UP).toPlainString()
                + " USD estimés).";
            for (RoleType role : List.of(RoleType.COMPTABLE, RoleType.DFIN)) {
                notifications.notifierRole(role, TypeNotification.PROJET_A_BUDGETER, "Besoins du projet modifiés", message,
                    "/budgets/projets", null);
            }
        }
        return consulter(id);
    }

    /**
     * Remplace les besoins d'un projet (02/12/2026 : aussi par le comptable, avant de créer le budget). La garde de rôle et
     * de statut est portée par l'appelant.
     */
    /** Prix d'un besoin en dollars, et prix tel que saisi (francs convertis au taux du jour). */
    BigDecimal[] prixUsdEtSaisi(BesoinRequest b) {
        BigDecimal prixSaisi = b.prixEstimeUsd().setScale(2, RoundingMode.HALF_UP);
        if (!"CDF".equals(b.devise())) {
            return new BigDecimal[] { prixSaisi, prixSaisi };
        }
        BigDecimal taux = conversion.tauxCourant();
        if (taux == null || taux.signum() <= 0) {
            throw new IllegalArgumentException("Aucun taux de change du jour : impossible de convertir un prix en francs.");
        }
        return new BigDecimal[] { prixSaisi.divide(taux, 2, RoundingMode.HALF_UP), prixSaisi };
    }

    void remplacerBesoins(Projet p, BesoinsRequest r) {
        Long id = p.id();
        if ("ENVOYE".equals(p.statut()) && r.besoins().isEmpty()) {
            throw new IllegalArgumentException("Le projet est chez le comptable : gardez au moins un besoin.");
        }
        jdbc.update("delete from projet_articles where projet_id = ?", id);
        int ordre = 0;
        BigDecimal taux = null;
        for (BesoinRequest b : r.besoins()) {
            // Prix saisi en francs : converti en dollars au taux du jour (le budget du projet est en dollars).
            boolean enFrancs = "CDF".equals(b.devise());
            BigDecimal prixSaisi = b.prixEstimeUsd().setScale(2, RoundingMode.HALF_UP);
            BigDecimal prixUsd = prixSaisi;
            if (enFrancs) {
                if (taux == null) taux = conversion.tauxCourant();
                if (taux == null || taux.signum() <= 0) {
                    throw new IllegalArgumentException("Aucun taux de change du jour : impossible de convertir un prix en francs.");
                }
                prixUsd = prixSaisi.divide(taux, 2, RoundingMode.HALF_UP);
            }
            jdbc.update("""
                insert into projet_articles (projet_id, designation, unite, quantite_prevue, prix_estime_usd, nature, compte_parent, ordre,
                                             devise_prix, prix_saisi)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, b.designation().trim(), vide(b.unite()), b.quantite(), prixUsd,
                b.nature(), "ACHAT".equals(b.nature()) ? ComptesProjetService.PARENT_ACHAT : ComptesProjetService.PARENT_ACQUISITION,
                ordre++, enFrancs ? "CDF" : "USD", prixSaisi);
        }
    }

    /** Envoi au comptable, qui crée le budget du projet ; le comptable et le DFIN sont prévenus. */
    @PreAuthorize(ECRITURE)
    @Transactional
    public Projet envoyer(Long id) {
        Projet p = projet(id);
        exigerModifiable(p);
        if (p.nombreBesoins() == 0) {
            throw new IllegalArgumentException("Ajoutez au moins un besoin avant d'envoyer le projet au comptable.");
        }
        jdbc.update("update projets set statut = 'ENVOYE', envoye_le = now(), motif_retour = null where id = ?", id);
        String message = p.code() + " — " + p.nom() + " : " + p.nombreBesoins() + " besoin(s), "
            + p.prevuUsd().setScale(2, RoundingMode.HALF_UP).toPlainString() + " USD estimés. Créez le budget du projet.";
        for (RoleType role : List.of(RoleType.COMPTABLE, RoleType.DFIN)) {
            notifications.notifierRole(role, TypeNotification.PROJET_A_BUDGETER, "Projet à budgéter", message, "/budgets/projets", null);
        }
        return projet(id);
    }

    @PreAuthorize(ECRITURE)
    @Transactional
    public Projet cloturer(Long id) {
        Projet p = projet(id);
        if (!"BUDGETE".equals(p.statut())) {
            throw new TransitionInvalideException("Seul un projet budgété se clôture.");
        }
        // Audit du 01/12/2026 : pas de clôture avec des biens encore en stock (sauf les immobilisations amorties, qui
        // restent au projet) ; ils sont sortis (utilisés) ou retournés au stock des projets d'abord.
        List<String> restants = articles(id).stream()
            .filter(a -> a.solde().signum() > 0 && !(a.estAcquisition() && a.amortissable()))
            .map(a -> a.designation() + " (" + a.solde().stripTrailingZeros().toPlainString() + ")")
            .toList();
        if (!restants.isEmpty()) {
            throw new TransitionInvalideException("Le projet " + p.code() + " a encore des biens en stock : "
                + String.join(", ", restants) + ". Sortez-les ou retournez-les au stock des projets avant de le clôturer.");
        }
        jdbc.update("update projets set statut = 'CLOTURE' where id = ?", id);
        return projet(id);
    }

    // ---------------------------------------------------------------------
    // Fiche de stock projet (aucune pièce comptable)
    // ---------------------------------------------------------------------

    @PreAuthorize(ECRITURE)
    @Transactional
    public Detail mouvement(Long projetId, MouvementRequest r) {
        verrouiller(r.articleId());   // audit du 01/12/2026 : deux mouvements simultanés ne rendent plus le solde négatif
        exigerProjetActif(projet(projetId));
        Article a = article(r.articleId());
        if (a.projetId() == null || !a.projetId().equals(projetId)) {
            throw new IllegalArgumentException("Cet article n'appartient pas à ce projet.");
        }
        BigDecimal q = r.quantite().setScale(3, RoundingMode.HALF_UP);
        LocalDate date = r.date() == null ? LocalDate.now() : r.date();
        String auteur = nom(currentUser.requireUser());
        switch (r.type()) {
            case "AJUSTEMENT" -> {
                // 03/12/2026 : un ajustement passe par le stock commun des projets, comme le retour. En plus : pris dans le
                // stock commun (affectation) ; en moins : rendu au stock commun (retour). L'exécuté du projet suit.
                if (q.signum() == 0) throw new IllegalArgumentException("Un ajustement porte sur une quantité non nulle.");
                if (a.solde().add(q).signum() < 0) throw stockInsuffisant(a);
                if (a.compteId() == null) {
                    throw new IllegalArgumentException("« " + a.designation() + " » n'a pas de compte « Projet — … » : il n'est pas "
                        + "relié au stock des projets.");
                }
                Long communId = articleDuStockCommun(a);
                verrouiller(communId);
                Article commun = article(communId);
                Projet p = projet(projetId);
                String note = vide(r.commentaire());
                if (q.signum() > 0) {
                    if (commun.solde().compareTo(q) < 0) {
                        throw new IllegalArgumentException("« " + a.designation() + " » : il ne reste que "
                            + commun.solde().stripTrailingZeros().toPlainString() + " dans le stock commun des projets.");
                    }
                    BigDecimal valeur = valeurDe(commun, q);
                    inserer(communId, date, "AFFECTATION_SORTIE", q.negate(), valeur.negate(), a.id(),
                        "Ajustement : affecté au projet " + p.code() + " — " + p.nom(), auteur);
                    inserer(a.id(), date, "AFFECTATION", q, valeur, communId,
                        note == null ? "Ajustement : reçu du stock commun des projets" : note, auteur);
                } else {
                    BigDecimal rendu = q.negate();
                    BigDecimal valeur = valeurDe(a, rendu);
                    inserer(a.id(), date, "RETOUR_STOCK", q, valeur.negate(), communId,
                        note == null ? "Ajustement : rendu au stock des projets" : note, auteur);
                    inserer(communId, date, "RETOUR_STOCK_ENTREE", rendu, valeur, a.id(),
                        "Ajustement : rendu par le projet " + p.code() + " — " + p.nom(), auteur);
                }
            }
            case "SORTIE" -> {
                if (a.estAcquisition()) {
                    throw new IllegalArgumentException("« " + a.designation() + " » est une acquisition : elle ne sort pas, elle "
                        + "revient au stock des projets à la fin ou à l'arrêt du projet (Retour).");
                }
                exigerPositive(q);
                if (a.solde().compareTo(q) < 0) throw stockInsuffisant(a);
                inserer(a.id(), date, "SORTIE", q.negate(), valeurDe(a, q).negate(), null, r.commentaire(), auteur);
            }
            case "RETOUR" -> {
                // Retour au stock des projets : le bien redevient disponible (réaffectable à n'importe quel projet) et
                // l'exécuté de ce projet diminue de sa valeur.
                exigerPositive(q);
                if (a.solde().compareTo(q) < 0) throw stockInsuffisant(a);
                if (a.estAcquisition() && a.amortissable()) {
                    throw new IllegalArgumentException("« " + a.designation() + " » est une immobilisation amortie : elle reste "
                        + "au projet et ne revient pas au stock des projets.");
                }
                if (a.compteId() == null) {
                    throw new IllegalArgumentException("« " + a.designation() + " » n'a pas de compte « Projet — … » : il ne peut pas "
                        + "revenir au stock des projets.");
                }
                Long commun = articleDuStockCommun(a);
                BigDecimal valeur = valeurDe(a, q);
                Projet p = projet(projetId);
                inserer(a.id(), date, "RETOUR_STOCK", q.negate(), valeur.negate(), commun,
                    vide(r.commentaire()) == null ? "Retour au stock des projets" : r.commentaire(), auteur);
                inserer(commun, date, "RETOUR_STOCK_ENTREE", q, valeur, a.id(), "Retour du projet " + p.code() + " — " + p.nom(), auteur);
            }
            // TRANSFERT direct : refusé (27/11/2026) ; le bien revient au stock des projets, puis le logisticien le réaffecte.
            default -> throw new IllegalArgumentException("Un bien affecté à un projet ne passe pas directement à un autre projet : "
                + "retournez-le au stock des projets, puis affectez-le.");
        }
        return consulter(projetId);
    }

    /**
     * Affecte au projet une quantité d'un achat qui attend dans le stock commun des projets (V169) : sortie du stock commun,
     * entrée dans l'article du projet sur le même compte (créé au besoin), au coût moyen. C'est cette affectation qui
     * exécute la ligne du budget du projet.
     */
    @PreAuthorize(ECRITURE)
    @Transactional
    public Article affecterArticle(Long articleId, AffectationRequest r) {
        verrouiller(articleId);   // audit du 01/12/2026 : deux affectations simultanées ne dépassent plus le stock commun
        Article a = article(articleId);
        if (a.projetId() != null) {
            throw new IllegalArgumentException("Cet article est déjà dans un projet : retournez-le d'abord au stock des projets.");
        }
        if (r.projetId() == null) {
            throw new IllegalArgumentException("Choisissez le projet qui reçoit le bien.");
        }
        Projet cible = projet(r.projetId());
        exigerProjetActif(cible);
        BigDecimal q = (r.quantite() == null ? a.solde() : r.quantite()).setScale(3, RoundingMode.HALF_UP);
        exigerPositive(q);
        if (a.solde().compareTo(q) < 0) throw stockInsuffisant(a);
        Long articleCible = articleDuTransfert(cible.id(), a);
        BigDecimal valeur = valeurDe(a, q);
        LocalDate date = LocalDate.now(com.mbsc.finapp.config.FuseauEntreprise.ZONE);
        String auteur = nom(currentUser.requireUser());
        String commentaire = "Affectation au projet " + cible.code() + " — " + cible.nom();
        inserer(a.id(), date, "AFFECTATION_SORTIE", q.negate(), valeur.negate(), articleCible, commentaire, auteur);
        inserer(articleCible, date, "AFFECTATION", q, valeur, a.id(), "Reçu du stock commun des projets", auteur);
        return article(articleCible);
    }

    /** Nouvelle quantité d'une affectation (03/12/2026). */
    public record AjustementAffectationRequest(@NotNull @DecimalMin("0.001") BigDecimal quantite) { }

    /**
     * Annule une affectation (03/12/2026) : le bien revient au stock commun des projets comme s'il n'avait jamais été
     * affecté (les deux mouvements, réception au projet et sortie du stock commun, sont retirés). Refusé si le projet a
     * déjà utilisé ou rendu une partie du bien (son solde ne couvre plus la quantité affectée).
     */
    @PreAuthorize(ECRITURE)
    @Transactional
    public Detail annulerAffectation(Long projetId, Long mouvementId) {
        long[] paire = paireAffectation(projetId, mouvementId);
        Article recu = article(paire[1]);
        BigDecimal q = jdbc.queryForObject("select quantite from projet_mouvements where id = ?", BigDecimal.class, mouvementId);
        if (recu.solde().compareTo(q) < 0) {
            throw new IllegalArgumentException("« " + recu.designation() + " » : le projet a déjà utilisé ou rendu une partie de ce bien "
                + "(solde " + recu.solde().stripTrailingZeros().toPlainString() + ") ; ajustez l'affectation plutôt que de l'annuler.");
        }
        jdbc.update("delete from projet_mouvements where id in (?, ?)", mouvementId, paire[0]);
        return consulter(projetId);
    }

    /**
     * Ajuste la quantité d'une affectation (03/12/2026) : plus (pris dans le stock commun des projets) ou moins (rendu au
     * stock commun), au même coût unitaire. Les deux mouvements de l'affectation sont corrigés ensemble.
     */
    @PreAuthorize(ECRITURE)
    @Transactional
    public Detail ajusterAffectation(Long projetId, Long mouvementId, AjustementAffectationRequest r) {
        long[] paire = paireAffectation(projetId, mouvementId);
        Map<String, Object> m = jdbc.queryForMap("select quantite, montant_usd, article_lie_id from projet_mouvements where id = ?", mouvementId);
        BigDecimal ancienne = (BigDecimal) m.get("quantite");
        BigDecimal montant = (BigDecimal) m.get("montant_usd");
        BigDecimal nouvelle = r.quantite().setScale(3, RoundingMode.HALF_UP);
        BigDecimal ecart = nouvelle.subtract(ancienne);
        if (ecart.signum() == 0) return consulter(projetId);
        Article recu = article(paire[1]);
        Article commun = article(((Number) m.get("article_lie_id")).longValue());
        if (ecart.signum() < 0 && recu.solde().add(ecart).signum() < 0) {
            throw new IllegalArgumentException("« " + recu.designation() + " » : le projet n'en a plus que "
                + recu.solde().stripTrailingZeros().toPlainString() + " ; l'affectation ne peut pas descendre à "
                + nouvelle.stripTrailingZeros().toPlainString() + ".");
        }
        if (ecart.signum() > 0 && commun.solde().compareTo(ecart) < 0) {
            throw new IllegalArgumentException("« " + commun.designation() + " » : il ne reste que "
                + commun.solde().stripTrailingZeros().toPlainString() + " dans le stock commun des projets.");
        }
        BigDecimal valeur = montant.multiply(nouvelle).divide(ancienne, 2, RoundingMode.HALF_UP);
        jdbc.update("update projet_mouvements set quantite = ?, montant_usd = ? where id = ?", nouvelle, valeur, mouvementId);
        jdbc.update("update projet_mouvements set quantite = ?, montant_usd = ? where id = ?", nouvelle.negate(), valeur.negate(), paire[0]);
        return consulter(projetId);
    }

    /**
     * Affectation {@code mouvementId} (réception au projet) et la sortie du stock commun qui l'accompagne ; verrouille les
     * deux articles. Renvoie {id de la sortie, id de l'article du projet}.
     */
    private long[] paireAffectation(Long projetId, Long mouvementId) {
        exigerProjetActif(projet(projetId));
        List<Map<String, Object>> l = jdbc.queryForList("""
            select m.id, m.article_id, m.article_lie_id, m.quantite, m.type, a.projet_id
            from projet_mouvements m join projet_articles a on a.id = m.article_id where m.id = ?
            """, mouvementId);
        if (l.isEmpty() || !"AFFECTATION".equals(l.get(0).get("type")) || l.get(0).get("projet_id") == null
                || ((Number) l.get(0).get("projet_id")).longValue() != projetId) {
            throw new IllegalArgumentException("Ce mouvement n'est pas une affectation de ce projet.");
        }
        long articleProjet = ((Number) l.get(0).get("article_id")).longValue();
        long articleCommun = ((Number) l.get(0).get("article_lie_id")).longValue();
        verrouiller(articleCommun);
        verrouiller(articleProjet);
        List<Long> sortie = jdbc.queryForList("""
            select id from projet_mouvements
            where article_id = ? and article_lie_id = ? and type = 'AFFECTATION_SORTIE' and quantite = ? and id < ?
            order by id desc limit 1
            """, Long.class, articleCommun, articleProjet, ((BigDecimal) l.get(0).get("quantite")).negate(), mouvementId);
        if (sortie.isEmpty()) {
            throw new IllegalArgumentException("La sortie du stock commun liée à cette affectation est introuvable.");
        }
        return new long[] { sortie.get(0), articleProjet };
    }

    /** Affecte une acquisition (fiche d'immobilisation) à un projet, ou la retire (projetId null). */
    @PreAuthorize(ECRITURE)
    @Transactional
    public Acquisition affecterAcquisition(Long immobilisationId, AffectationRequest r) {
        if (r.projetId() != null) exigerProjetActif(projet(r.projetId()));
        // Affectation définitive : une acquisition déjà affectée à un projet n'en change plus.
        Long actuel = jdbc.query("select projet_id from immobilisations where id = ?", (rs, i) -> (Long) rs.getObject(1), immobilisationId)
            .stream().findFirst().orElse(null);
        if (actuel != null) {
            throw new IllegalArgumentException("Cette acquisition est déjà affectée à un projet : elle ne peut plus en changer.");
        }
        int n = jdbc.update("update immobilisations set projet_id = ? where id = ?", r.projetId(), immobilisationId);
        if (n == 0) throw RessourceIntrouvableException.of("Immobilisation", immobilisationId);
        return jdbc.query(SELECT_ACQUISITION + " where i.id = ?", ACQUISITION, immobilisationId).get(0);
    }

    // ---------------------------------------------------------------------
    // Interne
    // ---------------------------------------------------------------------

    public Projet projet(Long id) {
        return jdbc.query(SELECT_PROJET + " where p.id = ?", PROJET, id).stream().findFirst()
            .orElseThrow(() -> RessourceIntrouvableException.of("Projet", id));
    }

    public List<Article> articles(Long projetId) {
        return jdbc.query(SELECT_ARTICLE + " where a.projet_id = ? group by a.id, c.numero, c.libelle order by a.ordre, a.id",
            ARTICLE, projetId);
    }

    public Article article(Long id) {
        return jdbc.query(SELECT_ARTICLE + " where a.id = ? group by a.id, c.numero, c.libelle", ARTICLE, id).stream().findFirst()
            .orElseThrow(() -> RessourceIntrouvableException.of("Article de projet", id));
    }

    public List<Mouvement> mouvements(Long projetId) {
        return jdbc.query("""
            select m.*, a.designation, n.reference as note_reference, pl.nom as projet_lie
            from projet_mouvements m join projet_articles a on a.id = m.article_id
            left join notes_frais n on n.id = m.note_id
            left join projet_articles al on al.id = m.article_lie_id left join projets pl on pl.id = al.projet_id
            where a.projet_id = ? order by m.date_mouvement desc, m.id desc
            """, (rs, i) -> new Mouvement(rs.getLong("id"), rs.getLong("article_id"), rs.getString("designation"),
            rs.getObject("date_mouvement", LocalDate.class), rs.getString("type"), rs.getBigDecimal("quantite"),
            rs.getBigDecimal("montant_usd"), (Long) rs.getObject("note_id"), rs.getString("note_reference"),
            rs.getString("projet_lie"), rs.getString("commentaire"), rs.getString("auteur")), projetId);
    }

    private static final String SELECT_ACQUISITION = """
        select i.id, i.reference, i.libelle, c.numero as compte, i.date_acquisition, i.valeur_acquisition, i.statut,
               i.projet_id, p.nom as projet_nom
        from immobilisations i left join comptes_ohada c on c.id = i.compte_immobilisation_id
        left join projets p on p.id = i.projet_id
        """;

    private static final RowMapper<Acquisition> ACQUISITION = (rs, i) -> new Acquisition(rs.getLong("id"),
        rs.getString("reference"), rs.getString("libelle"), rs.getString("compte"), rs.getObject("date_acquisition", LocalDate.class),
        rs.getBigDecimal("valeur_acquisition"), rs.getString("statut"), (Long) rs.getObject("projet_id"), rs.getString("projet_nom"));

    public List<Acquisition> acquisitions(Long projetId) {
        return jdbc.query(SELECT_ACQUISITION + " where i.projet_id = ? order by i.date_acquisition desc", ACQUISITION, projetId);
    }

    /** Dépenses en USD ; l'engagé convertit les notes en francs au taux d'engagement, sinon au taux du jour. */
    public Depenses depenses(Projet p) {
        // Prévu : la dernière version exécutée de la lignée du budget (révisions de révisions comprises, audit du
        // 01/12/2026 : seule la première révision était suivie), à défaut la version initiale.
        BigDecimal prevuBudget = p.budgetId() == null ? null : jdbc.queryForObject("""
            with recursive lignee as (
                select r.id, r.statut from budgets r where r.id = ?
                union all
                select r2.id, r2.statut from budgets r2 join lignee on r2.revision_de_id = lignee.id)
            select coalesce(sum(lb.montant_prevu), 0) from lignes_budget lb
            where lb.budget_id = coalesce((select max(id) from lignee where statut in ('EN_EXECUTION', 'CLOTURE')), ?)
            """, BigDecimal.class, p.budgetId(), p.budgetId());
        BigDecimal taux = tauxDuJour();
        List<NoteLiee> notes = jdbc.query("""
            select n.id, n.reference, n.objet, n.statut,
                   sum(case when n.devise = 'USD' then l.montant
                            else l.montant / nullif(coalesce(n.taux_engagement, ?), 0) end) as montant
            from notes_frais n join lignes_note_frais l on l.note_id = n.id
            join comptes_ohada c on c.id = l.compte_imputation_id
            where n.budget_secondaire_id = ? and lower(trim(c.libelle)) like 'projet%' and n.statut <> 'ANNULEE'
            group by n.id order by n.date_creation desc
            """, (rs, i) -> new NoteLiee(rs.getLong("id"), rs.getString("reference"), rs.getString("objet"), rs.getString("statut"),
            rs.getBigDecimal("montant") == null ? BigDecimal.ZERO : rs.getBigDecimal("montant").setScale(2, RoundingMode.HALF_UP)),
            taux, p.budgetId() == null ? -1L : p.budgetId());
        // Engagé : les biens payés disponibles dans le stock des projets sur les comptes de ce projet, pas encore affectés
        // (une note approuvée non payée ne compte pas).
        BigDecimal enAttente = jdbc.queryForObject("""
            select coalesce(sum(m.montant_usd), 0) from projet_mouvements m join projet_articles a on a.id = m.article_id
            where a.projet_id is null
              and a.compte_id in (select compte_id from projet_articles where projet_id = ? and compte_id is not null)
            """, BigDecimal.class, p.id());
        BigDecimal engage = enAttente;
        BigDecimal paye = p.payeUsd();
        BigDecimal reference = prevuBudget != null ? prevuBudget : p.prevuUsd();
        return new Depenses(prevuBudget, p.prevuUsd(), engage, paye, reference.subtract(engage).subtract(paye), notes);
    }

    private BigDecimal tauxDuJour() {
        try {
            BigDecimal t = conversion.tauxCourant();
            return t == null || t.signum() <= 0 ? BigDecimal.ONE : t;
        } catch (RuntimeException e) {
            return BigDecimal.ONE;
        }
    }

    /** Article du projet cible qui reçoit le transfert : même désignation, sinon créé (sans compte : pas un achat). */
    /** Article du stock commun des projets (sans projet) sur le compte de l'article, créé au besoin. */
    private Long articleDuStockCommun(Article a) {
        return jdbc.query("select id from projet_articles where compte_id = ? and projet_id is null", (rs, i) -> rs.getLong(1), a.compteId())
            .stream().findFirst()
            .orElseGet(() -> jdbc.queryForObject("""
                insert into projet_articles (projet_id, designation, unite, nature, compte_id) values (null, ?, ?, ?, ?) returning id
                """, Long.class, a.designation(), a.unite(), a.nature(), a.compteId()));
    }

    /** Article du projet qui reçoit : même compte « Projet — … » (sinon même désignation), créé au besoin. */
    private Long articleDuTransfert(Long projetCibleId, Article source) {
        return jdbc.query("""
                select id from projet_articles where projet_id = ?
                  and (compte_id = ? or (compte_id is null and lower(designation) = lower(?)))
                order by (compte_id is null), id limit 1
                """, (rs, i) -> rs.getLong(1), projetCibleId, source.compteId(), source.designation())
            .stream().findFirst()
            .orElseGet(() -> jdbc.queryForObject("""
                insert into projet_articles (projet_id, designation, unite, nature, compte_id, ordre)
                values (?, ?, ?, ?, ?, 1000) returning id
                """, Long.class, projetCibleId, source.designation(), source.unite(), source.nature(), source.compteId()));
    }

    /** Verrou de la ligne de l'article jusqu'à la fin de la transaction : le solde lu ensuite est à jour. */
    private void verrouiller(Long articleId) {
        if (jdbc.query("select id from projet_articles where id = ? for update", (rs, i) -> rs.getLong(1), articleId).isEmpty()) {
            throw RessourceIntrouvableException.of("Article de projet", articleId);
        }
    }

    /** Les biens ne circulent que sur un projet budgété (ni avant son budget, ni après sa clôture). */
    private static void exigerProjetActif(Projet p) {
        if (!"BUDGETE".equals(p.statut())) {
            throw new TransitionInvalideException("Le projet " + p.code() + " est « " + p.statut().toLowerCase()
                + " » : seuls les projets budgétés, pas encore clôturés, reçoivent ou utilisent des biens.");
        }
    }

    /** Valeur d'une quantité au coût moyen de l'article (valeur / solde). */
    private static BigDecimal valeurDe(Article a, BigDecimal q) {
        if (a.solde().signum() <= 0 || a.valeurUsd().signum() <= 0) return BigDecimal.ZERO;
        return a.valeurUsd().multiply(q.abs()).divide(a.solde(), 2, RoundingMode.HALF_UP).multiply(BigDecimal.valueOf(q.signum()));
    }

    public void inserer(Long articleId, LocalDate date, String type, BigDecimal quantite, BigDecimal montant, Long articleLie,
                 String commentaire, String auteur) {
        jdbc.update("""
            insert into projet_mouvements (article_id, date_mouvement, type, quantite, montant_usd, article_lie_id, commentaire, auteur)
            values (?, ?, ?, ?, ?, ?, ?, ?)
            """, articleId, date, type, quantite, montant, articleLie, vide(commentaire), auteur);
    }

    /**
     * Besoins modifiables (29/11/2026) : en brouillon, retourné, et aussi envoyé au comptable tant qu'il n'a pas créé le
     * budget du projet (après, le budget part dans le circuit DA puis DFIN : la liste ne change plus).
     */
    private static void exigerBesoinsModifiables(Projet p) {
        if (!List.of("BROUILLON", "RETOURNE", "ENVOYE").contains(p.statut())) {
            throw new TransitionInvalideException("Le projet " + p.code() + " est « " + p.statut().toLowerCase()
                + " » : son budget est créé, sa liste de besoins ne se modifie plus.");
        }
    }

    private static void exigerModifiable(Projet p) {
        if (!"BROUILLON".equals(p.statut()) && !"RETOURNE".equals(p.statut())) {
            throw new TransitionInvalideException("Le projet " + p.code() + " est « " + p.statut().toLowerCase()
                + " » : sa liste de besoins ne se modifie plus.");
        }
    }

    private static void exigerPositive(BigDecimal q) {
        if (q.signum() <= 0) throw new IllegalArgumentException("La quantité doit être positive.");
    }

    private static IllegalArgumentException stockInsuffisant(Article a) {
        return new IllegalArgumentException("Stock insuffisant pour « " + a.designation() + " » : "
            + a.solde().stripTrailingZeros().toPlainString() + (a.unite() == null ? "" : " " + a.unite()) + " disponible(s).");
    }

    static String nom(User u) {
        if (u == null) return null;
        String n = ((u.getPrenom() == null ? "" : u.getPrenom()) + " " + (u.getNom() == null ? "" : u.getNom())).trim();
        return n.isEmpty() ? u.getEmail() : n;
    }

    private static String vide(String s) {
        return StringUtils.hasText(s) ? s.trim() : null;
    }
}
