package com.mbsc.finapp.service.projet;

import com.mbsc.finapp.domain.CompteOHADA;
import com.mbsc.finapp.domain.enums.DureeBudget;
import com.mbsc.finapp.domain.enums.RoleType;
import com.mbsc.finapp.domain.enums.TypeBudget;
import com.mbsc.finapp.domain.enums.TypeNotification;
import com.mbsc.finapp.dto.budget.BudgetRequest;
import com.mbsc.finapp.dto.budget.BudgetResponse;
import com.mbsc.finapp.dto.budget.LigneBudgetRequest;
import com.mbsc.finapp.exception.TransitionInvalideException;
import com.mbsc.finapp.service.BudgetLignesModifiees;
import com.mbsc.finapp.service.BudgetMisEnExecution;
import com.mbsc.finapp.service.BudgetService;
import com.mbsc.finapp.service.NotificationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Projets (V167), côté comptable : à partir de la liste de besoins envoyée par la logistique, le comptable (ou le DFIN)
 * crée un sous-compte « Projet — <désignation> » par besoin (6588 pour un achat divers ; 6058 ou un compte 21 à 24 pour une
 * acquisition), puis le budget SECONDAIRE du projet en brouillon, une ligne par sous-compte. Il le soumet ensuite depuis
 * la page du budget : le DA l'approuve, le DFIN le met en exécution (circuit des budgets, inchangé).
 */
@Service
@RequiredArgsConstructor
public class ProjetBudgetService {

    static final String COMPTABILITE = "hasAnyRole('COMPTABLE', 'DFIN')";

    private final JdbcTemplate jdbc;
    private final ProjetService projets;
    private final ComptesProjetService comptesProjet;
    private final BudgetService budgets;
    private final NotificationService notifications;

    /** Choix du comptable pour un besoin : nature, compte parent (acquisition), prix et quantité confirmés. */
    public record ChoixBesoin(@NotNull Long articleId, @NotNull @Pattern(regexp = "ACHAT|ACQUISITION") String nature,
                              String compteParent, @NotNull @DecimalMin("0.001") BigDecimal quantite,
                              @NotNull @DecimalMin("0.00") BigDecimal prixEstimeUsd) { }

    public record CreationBudgetRequest(@NotNull @Min(2000) @Max(2100) Integer exercice, DureeBudget duree,
                                        @Min(1) @Max(12) Integer periode, @NotNull @Valid List<ChoixBesoin> besoins) { }

    public record RetourRequest(@NotBlank @Size(max = 1000) String motif) { }

    /** Projets envoyés par la logistique (à budgéter), puis ceux déjà budgétés. */
    @PreAuthorize(COMPTABILITE)
    @Transactional(readOnly = true)
    public List<ProjetService.Projet> aBudgeter() {
        return projets.lister().stream()
            .filter(p -> List.of("ENVOYE", "BUDGETE", "RETOURNE").contains(p.statut()))
            .toList();
    }

    @PreAuthorize(COMPTABILITE)
    @Transactional(readOnly = true)
    public ProjetService.Detail consulter(Long id) {
        return projets.consulter(id);
    }

    /**
     * Le comptable (ou le DFIN) modifie la liste des besoins d'un projet envoyé, avant d'en créer le budget (02/12/2026) :
     * désignation, nature, unité, quantité, prix, ajout ou retrait d'un besoin. La logistique est prévenue.
     */
    @PreAuthorize(COMPTABILITE)
    @Transactional
    public ProjetService.Detail modifierBesoins(Long id, ProjetService.BesoinsRequest r) {
        ProjetService.Projet p = projets.projet(id);
        if ("BUDGETE".equals(p.statut())) {
            return modifierBesoinsEtBudget(p, r);
        }
        exigerEnvoye(p);
        projets.remplacerBesoins(p, r);
        ProjetService.Projet maj = projets.projet(id);
        notifications.notifierRole(RoleType.LOGISTIQUE, TypeNotification.PROJET_A_BUDGETER, "Besoins du projet modifiés par le comptable",
            maj.code() + " — " + maj.nom() + " : " + maj.nombreBesoins() + " besoin(s), "
                + maj.prevuUsd().setScale(2, RoundingMode.HALF_UP).toPlainString() + " USD estimés.",
            "/logistique/projets/" + id, null);
        return projets.consulter(id);
    }

    /** Retour à la logistique avec un motif (besoin à préciser, prix irréaliste...). */
    @PreAuthorize(COMPTABILITE)
    @Transactional
    public ProjetService.Projet retourner(Long id, RetourRequest r) {
        ProjetService.Projet p = projets.projet(id);
        exigerEnvoye(p);
        jdbc.update("update projets set statut = 'RETOURNE', motif_retour = ? where id = ?", r.motif().trim(), id);
        notifications.notifierRole(RoleType.LOGISTIQUE, TypeNotification.PROJET_RETOURNE, "Projet retourné",
            p.code() + " — " + p.nom() + " : " + r.motif().trim(), "/logistique/projets/" + id, null);
        return projets.projet(id);
    }

    /**
     * Crée les sous-comptes « Projet … » puis le budget secondaire du projet (brouillon). Renvoie le budget, que le
     * comptable soumet ensuite au DA depuis sa page.
     */
    @PreAuthorize(COMPTABILITE)
    @Transactional
    public BudgetResponse creerBudget(Long id, CreationBudgetRequest r) {
        ProjetService.Projet p = projets.projet(id);
        exigerEnvoye(p);
        Map<Long, ChoixBesoin> choix = new HashMap<>();
        r.besoins().forEach(c -> choix.put(c.articleId(), c));
        List<ProjetService.Article> articles = projets.articles(id);
        if (articles.isEmpty()) {
            throw new IllegalArgumentException("Ce projet n'a aucun besoin.");
        }
        // Audit du 01/12/2026 : la logistique peut modifier la liste tant que le budget n'est pas créé ; si elle l'a fait
        // pendant que le comptable préparait le budget, ses choix (comptes, prix) portaient sur l'ancienne liste et étaient
        // ignorés sans le dire. Le comptable recharge plutôt la liste à jour.
        java.util.Set<Long> actuels = articles.stream().map(ProjetService.Article::id).collect(java.util.stream.Collectors.toSet());
        if (!choix.isEmpty() && !choix.keySet().equals(actuels)) {
            throw new TransitionInvalideException("La logistique a modifié la liste de besoins de " + p.code()
                + " pendant la préparation du budget : rechargez la page pour partir de la liste à jour.");
        }

        List<LigneBudgetRequest> lignes = new ArrayList<>();
        for (ProjetService.Article a : articles) {
            ChoixBesoin c = choix.get(a.id());
            String nature = c == null ? a.nature() : c.nature();
            BigDecimal quantite = c == null ? a.quantitePrevue() : c.quantite();
            BigDecimal prix = (c == null ? a.prixEstimeUsd() : c.prixEstimeUsd()).setScale(2, RoundingMode.HALF_UP);
            String parent = "ACHAT".equals(nature) ? ComptesProjetService.PARENT_ACHAT
                : c != null && c.compteParent() != null && !c.compteParent().isBlank() ? c.compteParent().trim()
                : ComptesProjetService.PARENT_ACQUISITION;
            if ("ACQUISITION".equals(nature) && !ComptesProjetService.parentAcquisitionAdmis(parent)) {
                throw new IllegalArgumentException("« " + a.designation() + " » : une acquisition s'impute à 6058 ou à un compte "
                    + "d'immobilisation 21 à 24 (pas " + parent + ").");
            }
            CompteOHADA compte = comptesProjet.compteDuBesoin(parent, a.designation());
            jdbc.update("""
                update projet_articles set nature = ?, compte_parent = ?, quantite_prevue = ?, prix_estime_usd = ?, compte_id = ?
                where id = ?
                """, nature, parent, quantite, prix, compte.getId(), a.id());
            BigDecimal montant = quantite.multiply(prix).setScale(2, RoundingMode.HALF_UP);
            if (montant.signum() > 0) {
                lignes.add(new LigneBudgetRequest(compte.getNumero(), null, montant,
                    a.designation() + " — " + quantite.stripTrailingZeros().toPlainString()
                        + (a.unite() == null ? "" : " " + a.unite()) + " × " + prix.toPlainString() + " USD", null));
            }
        }
        if (lignes.isEmpty()) {
            throw new IllegalArgumentException("Aucun besoin n'a de montant : renseignez les prix estimés.");
        }
        DureeBudget duree = r.duree() == null ? DureeBudget.ANNUEL : r.duree();
        BudgetResponse budget = budgets.creer(new BudgetRequest("Projet " + p.nom(), r.exercice(),
            "Budget du projet " + p.code() + " (" + p.nom() + "), établi d'après la liste de besoins de la logistique.",
            lignes, duree, duree == DureeBudget.ANNUEL ? 1 : (r.periode() == null ? 1 : r.periode()), TypeBudget.SECONDAIRE));
        // Créer le budget valide l'état de besoins : il part aussitôt dans le circuit (comptable -> DFIN, qui le vérifie ->
        // DA, qui l'approuve -> DFIN, qui le met en exécution).
        budget = budgets.soumettre(budget.id());
        jdbc.update("update projets set statut = 'BUDGETE', budget_id = ?, budgete_le = now(), motif_retour = null where id = ?",
            budget.id(), id);
        notifications.notifierRole(RoleType.LOGISTIQUE, TypeNotification.PROJET_BUDGETE, "Budget du projet créé",
            p.code() + " — " + p.nom() + " : budget " + budget.reference() + " créé et envoyé au DFIN, puis au DA pour approbation.",
            "/logistique/projets/" + id, null);
        return budget;
    }

    private static void exigerEnvoye(ProjetService.Projet p) {
        if (!"ENVOYE".equals(p.statut())) {
            throw new TransitionInvalideException("Le projet " + p.code() + " n'attend pas de budget (statut « "
                + p.statut().toLowerCase() + " »).");
        }
    }

    // ---------------------------------------------------------------------
    // Besoins alignés sur le budget du projet (03/12/2026)
    // ---------------------------------------------------------------------

    @org.springframework.context.event.EventListener
    @Transactional
    public void apresModificationDuBudget(BudgetLignesModifiees e) {
        synchroniserBesoins(e.budgetId());
    }

    @org.springframework.context.event.EventListener
    @Transactional
    public void apresMiseEnExecution(BudgetMisEnExecution e) {
        synchroniserBesoins(e.budgetId());
    }

    /**
     * Le comptable modifie le budget d'un projet (brouillon, simulation appliquée, révision mise en exécution) : chaque
     * besoin prend le montant de sa ligne. Le prix unitaire est gardé, la quantité prévue (fiche de stock) suit :
     * quantité = montant / prix. Une ligne ajoutée sur un compte « Projet … » devient un besoin (1 × montant) ; un besoin
     * dont la ligne a disparu est retiré (ramené à 0 s'il a déjà des mouvements). La logistique est prévenue.
     * Une simulation ou une révision encore en préparation ne touche pas aux besoins.
     */
    int synchroniserBesoins(Long budgetId) {
        List<Map<String, Object>> b = jdbc.queryForList(
            "select type_budget, simulation_de_id, revision_de_id, statut from budgets where id = ?", budgetId);
        if (b.isEmpty() || !"SECONDAIRE".equals(b.get(0).get("type_budget")) || b.get(0).get("simulation_de_id") != null) {
            return 0;
        }
        if (b.get(0).get("revision_de_id") != null && !"EN_EXECUTION".equals(b.get(0).get("statut"))) {
            return 0;
        }
        Long racine = jdbc.queryForObject("""
            with recursive r as (select id, revision_de_id from budgets where id = ?
                                 union all select p.id, p.revision_de_id from budgets p join r on p.id = r.revision_de_id)
            select id from r where revision_de_id is null
            """, Long.class, budgetId);
        List<Long> ids = jdbc.queryForList("select id from projets where budget_id = ? order by id", Long.class, racine);
        if (ids.isEmpty()) {
            return 0;
        }
        Long projetId = ids.get(0);
        Map<Long, BigDecimal> montants = new java.util.LinkedHashMap<>();
        jdbc.query("select compte_id, sum(montant_prevu) as m from lignes_budget where budget_id = ? group by compte_id order by min(id)",
            rs -> { montants.put(rs.getLong("compte_id"), rs.getBigDecimal("m")); }, budgetId);

        int changes = 0;
        for (Map<String, Object> a : jdbc.queryForList(
                "select id, compte_id, quantite_prevue, prix_estime_usd from projet_articles where projet_id = ?", projetId)) {
            Long articleId = ((Number) a.get("id")).longValue();
            Long compteId = a.get("compte_id") == null ? null : ((Number) a.get("compte_id")).longValue();
            if (compteId == null) continue;
            BigDecimal montant = montants.remove(compteId);
            BigDecimal quantite = (BigDecimal) a.get("quantite_prevue");
            BigDecimal prix = (BigDecimal) a.get("prix_estime_usd");
            if (montant == null) {
                Integer mvts = jdbc.queryForObject("select count(*) from projet_mouvements where article_id = ?", Integer.class, articleId);
                if (mvts != null && mvts > 0) {
                    if (quantite.signum() != 0) {
                        jdbc.update("update projet_articles set quantite_prevue = 0 where id = ?", articleId);
                        changes++;
                    }
                } else {
                    jdbc.update("delete from projet_articles where id = ?", articleId);
                    changes++;
                }
                continue;
            }
            BigDecimal actuel = quantite.multiply(prix).setScale(2, RoundingMode.HALF_UP);
            if (actuel.subtract(montant).abs().compareTo(new BigDecimal("0.01")) < 0) continue;
            if (prix.signum() > 0) {
                jdbc.update("update projet_articles set quantite_prevue = ? where id = ?",
                    montant.divide(prix, 3, RoundingMode.HALF_UP), articleId);
            } else {
                jdbc.update("update projet_articles set quantite_prevue = 1, prix_estime_usd = ?, devise_prix = 'USD', prix_saisi = ? where id = ?",
                    montant, montant, articleId);
            }
            changes++;
        }
        // Lignes ajoutées par le comptable sur un compte « Projet … » : nouveaux besoins.
        for (Map.Entry<Long, BigDecimal> e : montants.entrySet()) {
            List<Map<String, Object>> c = jdbc.queryForList("""
                select c.numero, c.libelle, p.numero as parent from comptes_ohada c left join comptes_ohada p on p.id = c.parent_id
                where c.id = ?
                """, e.getKey());
            if (c.isEmpty() || !ComptesProjetService.estCompteProjet((String) c.get(0).get("libelle"))) continue;
            String libelle = (String) c.get(0).get("libelle");
            String designation = libelle.replaceFirst("^(?i)projet\\s*[—–-]?\\s*", "").trim();
            String numero = (String) c.get(0).get("numero");
            Integer ordre = jdbc.queryForObject("select coalesce(max(ordre), -1) + 1 from projet_articles where projet_id = ?",
                Integer.class, projetId);
            jdbc.update("""
                insert into projet_articles (projet_id, designation, unite, quantite_prevue, prix_estime_usd, nature, compte_parent,
                                             compte_id, ordre, devise_prix, prix_saisi)
                values (?, ?, null, 1, ?, ?, ?, ?, ?, 'USD', ?)
                """, projetId, designation.isEmpty() ? libelle : designation, e.getValue(),
                numero.startsWith("2") ? "ACQUISITION" : "ACHAT", c.get(0).get("parent"), e.getKey(), ordre, e.getValue());
            changes++;
        }
        if (changes > 0) {
            ProjetService.Projet p = projets.projet(projetId);
            notifications.notifierRole(RoleType.LOGISTIQUE, TypeNotification.PROJET_A_BUDGETER, "Besoins du projet mis à jour",
                p.code() + " — " + p.nom() + " : le comptable a modifié le budget du projet ; besoins et quantités prévues alignés ("
                    + p.prevuUsd().setScale(2, RoundingMode.HALF_UP).toPlainString() + " USD).",
                "/logistique/projets/" + projetId, null);
        }
        return changes;
    }

    // ---------------------------------------------------------------------
    // Projet budgété : le comptable modifie les besoins, le budget envoyé au DA suit (03/12/2026)
    // ---------------------------------------------------------------------

    private static final List<String> BUDGET_MODIFIABLE = List.of("BROUILLON", "A_VERIFIER_DFIN", "SOUMIS");

    /**
     * Projet dont le budget est créé mais pas encore approuvé : le comptable modifie ici la liste des besoins (quantités,
     * prix, ajout, retrait) au lieu de passer par la simulation du budget. Les besoins sont mis à jour en place (leurs
     * comptes « Projet … » sont gardés ; un nouveau besoin reçoit son compte), puis le budget suit : brouillon modifié
     * directement, budget chez le DFIN ou le DA mis à jour par une simulation appliquée aussitôt (copie de soumission,
     * notification du DFIN ou du DA). La logistique est prévenue.
     */
    private ProjetService.Detail modifierBesoinsEtBudget(ProjetService.Projet p, ProjetService.BesoinsRequest r) {
        if (r.besoins().isEmpty()) {
            throw new IllegalArgumentException("Gardez au moins un besoin dans le projet.");
        }
        Long version = jdbc.queryForObject("""
            with recursive lignee as (select id from budgets where id = ?
                                      union all select b.id from budgets b join lignee l on b.revision_de_id = l.id)
            select max(id) from lignee
            """, Long.class, p.budgetId());
        Map<String, Object> budget = jdbc.queryForMap(
            "select statut, intitule, exercice, observation, duree, periode from budgets where id = ?", version);
        if (!BUDGET_MODIFIABLE.contains((String) budget.get("statut"))) {
            throw new TransitionInvalideException("Le budget du projet " + p.code() + " est déjà « "
                + budget.get("statut").toString().toLowerCase() + " » : ses besoins ne se modifient plus ici (faites une révision du budget).");
        }

        // Besoins mis à jour en place.
        Map<Long, ProjetService.Article> existants = new HashMap<>();
        projets.articles(p.id()).forEach(a -> existants.put(a.id(), a));
        java.util.Set<Long> gardes = new java.util.HashSet<>();
        int ordre = 0;
        for (ProjetService.BesoinRequest b : r.besoins()) {
            BigDecimal[] prix = projets.prixUsdEtSaisi(b);
            String devise = "CDF".equals(b.devise()) ? "CDF" : "USD";
            ProjetService.Article a = b.id() == null ? null : existants.get(b.id());
            if (a != null) {
                gardes.add(a.id());
                jdbc.update("""
                    update projet_articles set designation = ?, unite = ?, quantite_prevue = ?, prix_estime_usd = ?, nature = ?,
                                               devise_prix = ?, prix_saisi = ?, ordre = ?
                    where id = ?
                    """, b.designation().trim(), vide(b.unite()), b.quantite(), prix[0], b.nature(), devise, prix[1], ordre++, a.id());
            } else {
                String parent = "ACHAT".equals(b.nature()) ? ComptesProjetService.PARENT_ACHAT : ComptesProjetService.PARENT_ACQUISITION;
                CompteOHADA compte = comptesProjet.compteDuBesoin(parent, b.designation());
                jdbc.update("""
                    insert into projet_articles (projet_id, designation, unite, quantite_prevue, prix_estime_usd, nature, compte_parent,
                                                 compte_id, ordre, devise_prix, prix_saisi)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, p.id(), b.designation().trim(), vide(b.unite()), b.quantite(), prix[0], b.nature(), parent, compte.getId(),
                    ordre++, devise, prix[1]);
            }
        }
        for (ProjetService.Article a : existants.values()) {
            if (gardes.contains(a.id())) continue;
            Integer mvts = jdbc.queryForObject("select count(*) from projet_mouvements where article_id = ?", Integer.class, a.id());
            if (mvts != null && mvts > 0) {
                throw new IllegalArgumentException("« " + a.designation() + " » a déjà des mouvements de stock : il ne peut pas être retiré.");
            }
            jdbc.update("delete from projet_articles where id = ?", a.id());
        }

        // Lignes du budget refaites d'après les besoins.
        List<LigneBudgetRequest> lignes = new ArrayList<>();
        for (ProjetService.Article a : projets.articles(p.id())) {
            BigDecimal montant = a.quantitePrevue().multiply(a.prixEstimeUsd()).setScale(2, RoundingMode.HALF_UP);
            if (montant.signum() > 0 && a.compteNumero() != null) {
                lignes.add(new LigneBudgetRequest(a.compteNumero(), null, montant,
                    a.designation() + " — " + a.quantitePrevue().stripTrailingZeros().toPlainString()
                        + (a.unite() == null ? "" : " " + a.unite()) + " × " + a.prixEstimeUsd().toPlainString() + " USD", null));
            }
        }
        if (lignes.isEmpty()) {
            throw new IllegalArgumentException("Aucun besoin n'a de montant : renseignez les prix estimés.");
        }
        DureeBudget duree = DureeBudget.valueOf((String) budget.get("duree"));
        BudgetRequest req = new BudgetRequest((String) budget.get("intitule"), ((Number) budget.get("exercice")).intValue(),
            (String) budget.get("observation"), lignes, duree, ((Number) budget.get("periode")).intValue(), TypeBudget.SECONDAIRE);
        String reference = budgets.mettreAJourDepuisProjet(version, req).reference();

        ProjetService.Projet maj = projets.projet(p.id());
        notifications.notifierRole(RoleType.LOGISTIQUE, TypeNotification.PROJET_A_BUDGETER, "Besoins du projet modifiés par le comptable",
            maj.code() + " — " + maj.nom() + " : " + maj.nombreBesoins() + " besoin(s), "
                + maj.prevuUsd().setScale(2, RoundingMode.HALF_UP).toPlainString() + " USD ; budget " + reference + " mis à jour.",
            "/logistique/projets/" + p.id(), null);
        return projets.consulter(p.id());
    }

    private static String vide(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
