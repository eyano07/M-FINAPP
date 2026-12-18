package com.mbsc.finapp.service;

import com.mbsc.finapp.audit.AuditService;
import com.mbsc.finapp.domain.Article;
import com.mbsc.finapp.domain.enums.Devise;
import com.mbsc.finapp.domain.enums.SensTransaction;
import com.mbsc.finapp.domain.enums.TypeArticle;
import com.mbsc.finapp.dto.notes.LigneNoteFraisRequest;
import com.mbsc.finapp.dto.notes.NoteFraisDetailResponse;
import com.mbsc.finapp.dto.notes.NoteFraisRequest;
import com.mbsc.finapp.exception.RessourceIntrouvableException;
import com.mbsc.finapp.repository.ArticleRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Demande d'achat de la logistique (29/11/2026), comme la demande d'achat de boissons : « Ajouter du stock » ne touche
 * plus le stock directement. Elle crée une note de frais d'achat de marchandise (une ligne par article, au prix unitaire
 * × quantité, avec son entrepôt), plus une ligne de transport et manutention si elle est saisie, et la soumet au circuit
 * habituel (DFIN, DA, DFIN, caisse). Le stock n'augmente qu'au paiement de la note (StockService
 * .entreesDepuisNoteFraisInterne), frais d'approche compris dans le coût d'entrée.
 */
@Service
@RequiredArgsConstructor
public class AchatStockService {

    private final NoteFraisService notesFrais;
    private final ArticleRepository articles;
    private final com.mbsc.finapp.repository.FournisseurRepository fournisseurs;
    private final NotificationService notifications;

    public record LigneAchat(@NotNull Long articleId, Long entrepotId,
                             @NotNull @DecimalMin("0.001") BigDecimal quantite,
                             @NotNull @DecimalMin("0.01") BigDecimal prixUnitaire,
                             /** true si l'achat de cet article est soumis à la TVA : le prix unitaire est HT, la TVA s'ajoute (taux du système). */
                             Boolean soumisTva) { }

    /** Fournisseur choisi parmi les fiches enregistrées (pas de saisie libre). */
    public record AchatRequest(@NotNull Long fournisseurId, Devise devise,
                               @NotEmpty @Valid List<LigneAchat> lignes,
                               @DecimalMin("0.00") BigDecimal fraisApproche,
                               @Size(max = 1000) String description,
                               @Size(max = 1000) String justificationBudget) { }

    public record AchatResponse(Long id, String reference, String statut, BigDecimal montant, String devise) { }

    @PreAuthorize("hasAnyRole('LOGISTIQUE', 'ADMIN')")
    @Transactional
    public AchatResponse demander(AchatRequest r) {
        Devise devise = r.devise() == null ? Devise.USD : r.devise();
        com.mbsc.finapp.domain.Fournisseur fournisseur = fournisseurs.findById(r.fournisseurId())
            .orElseThrow(() -> RessourceIntrouvableException.of("Fournisseur", r.fournisseurId()));
        Set<Long> vus = new HashSet<>();
        List<LigneNoteFraisRequest> lignes = new ArrayList<>();
        List<String> noms = new ArrayList<>();
        for (LigneAchat l : r.lignes()) {
            Article a = articles.findById(l.articleId()).orElseThrow(() -> RessourceIntrouvableException.of("Article", l.articleId()));
            if (a.getType() == TypeArticle.SERVICE) {
                throw new IllegalArgumentException("« " + a.getLibelle() + " » est un service : il n'a pas de stock.");
            }
            if (!a.isActif()) {
                throw new IllegalArgumentException("L'article « " + a.getLibelle() + " » est désactivé.");
            }
            if (!vus.add(a.getId() * 31 + (l.entrepotId() == null ? 0 : l.entrepotId()))) {
                throw new IllegalArgumentException("« " + a.getLibelle() + " » figure deux fois pour le même entrepôt : regroupez les quantités.");
            }
            String unite = a.getUniteMesure() == null ? "" : " " + a.getUniteMesure();
            String description = a.getLibelle() + " — " + l.quantite().stripTrailingZeros().toPlainString() + unite;
            // Ligne d'achat : le montant est le PRIX UNITAIRE, la note le multiplie par la quantité.
            lignes.add(new LigneNoteFraisRequest(l.prixUnitaire().setScale(2, RoundingMode.HALF_UP), null,
                description.length() > 500 ? description.substring(0, 500) : description,
                true, l.quantite(), a.getId(), null, l.entrepotId(), Boolean.TRUE.equals(l.soumisTva()), null, false, false));
            noms.add(a.getLibelle());
        }
        if (r.fraisApproche() != null && r.fraisApproche().signum() > 0) {
            lignes.add(new LigneNoteFraisRequest(r.fraisApproche().setScale(2, RoundingMode.HALF_UP), null,
                "Transport et manutention", false, null, null, null, null, false, null, false, true));
        }
        String objet = "Achat de marchandises — " + String.join(", ", noms);
        if (objet.length() > 200) objet = objet.substring(0, 197) + "...";
        NoteFraisDetailResponse note = notesFrais.creerEtSoumettreAchatInterne(new NoteFraisRequest(objet,
                fournisseur.getNom(), StringUtils.hasText(r.description()) ? r.description().trim() : null, devise,
                SensTransaction.DECAISSEMENT, lignes,
                StringUtils.hasText(r.justificationBudget()) ? r.justificationBudget().trim() : null, null),
            "Demande d'achat de la logistique", "Demande d'achat de marchandises (logistique)");
        // Le comptable est prévenu de la demande de la logistique : il la voit et peut l'annuler ; le DFIN la vérifie.
        notifications.notifierRole(com.mbsc.finapp.domain.enums.RoleType.COMPTABLE,
            com.mbsc.finapp.domain.enums.TypeNotification.NOTE_SOUMISE, "Demande d'achat de la logistique",
            note.reference() + " — " + objet + " (" + fournisseur.getNom() + ")", "/notes-frais/" + note.id(), null);
        AuditService.detailler("Demande d'achat de marchandises : note " + note.reference() + " (" + note.montant().toPlainString()
            + " " + note.devise() + ") soumise au DFIN.");
        return new AchatResponse(note.id(), note.reference(), note.statut().name(), note.montant(), note.devise().name());
    }
}
