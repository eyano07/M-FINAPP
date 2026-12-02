package com.mbsc.finapp.dto.notes;

import com.mbsc.finapp.domain.NoteFrais;
import com.mbsc.finapp.domain.enums.Devise;
import com.mbsc.finapp.domain.enums.PrioriteNote;
import com.mbsc.finapp.domain.enums.SensTransaction;
import com.mbsc.finapp.domain.enums.StatutNote;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Vue detaillee d'une note de frais : entete + lignes de depense + pieces
 * jointes + chronologie complete du workflow.
 */
public record NoteFraisDetailResponse(
    Long id,
    String reference,
    String objet,
    String beneficiaire,
    String description,
    BigDecimal montant,
    Devise devise,
    StatutNote statut,
    SensTransaction sens,
    PrioriteNote priorite,
    String demandeurNom,
    String demandeurFonction,
    String demandeurEmail,
    List<LigneNoteFraisResponse> lignes,
    List<PieceJointeResponse> piecesJointes,
    Instant dateCreation,
    Instant dateMaj,
    List<ObservationResponse> observations,
    /** Controle budgetaire releve a la soumission (null avant) ; le controle a jour : GET /notes-frais/{id}/controle-budgetaire. */
    com.mbsc.finapp.domain.enums.StatutControleBudget statutBudget,
    String justificationBudget,
    String budgetReference,
    /** STANDARD, PAIE ou IMPOT_PAIE (notes du module DRH, comptes imposés). */
    com.mbsc.finapp.domain.enums.CategorieNote categorie,
    Integer paieMois,
    Integer paieAnnee,
    com.mbsc.finapp.domain.enums.OrganismePaie organismePaie,
    /** Service qui engage la depense (null : aucun), et son responsable. */
    Long serviceId,
    String serviceNom,
    String serviceResponsable,
    boolean serviceActif,
    /** Retours de fonds demandes apres paiement (reductions de la note), du plus ancien au plus recent. */
    List<RetourFondsResponse> retoursFonds,
    /** true si une demande attend l'argent a la caisse. */
    boolean retourEnAttente,
    /** Budget secondaire de la note (V162) ; null : budget principal. */
    Long budgetSecondaireId,
    String budgetSecondaireReference,
    String budgetSecondaireIntitule,
    /** Dépense déclarée hors budget par le demandeur (V163). */
    boolean horsBudget,
    /** Note de la logistique (créée par LOGISTIQUE ou GEST_PATRIMOINE) : le comptable peut en corriger les comptes. */
    boolean noteLogistique
) {
    public static NoteFraisDetailResponse from(NoteFrais n) {
        var createur = n.getCreateur();
        String createurNom = createur == null ? null
            : ((createur.getPrenom() == null ? "" : createur.getPrenom()) + " "
             + (createur.getNom() == null ? "" : createur.getNom())).trim();

        List<ObservationResponse> timeline = n.getObservations().stream()
            .map(ObservationResponse::from)
            .toList();
        List<LigneNoteFraisResponse> lignes = n.getLignes().stream()
            .map(LigneNoteFraisResponse::from)
            .toList();
        List<PieceJointeResponse> pieces = n.getPiecesJointes().stream()
            .map(PieceJointeResponse::from)
            .toList();

        return new NoteFraisDetailResponse(
            n.getId(),
            n.getReference(),
            n.getObjet(),
            n.getBeneficiaire(),
            n.getDescription(),
            n.getMontant(),
            n.getDevise(),
            n.getStatut(),
            n.getSens(),
            n.getPriorite(),
            createurNom,
            ObservationResponse.fonctionDe(createur),
            createur == null ? null : createur.getEmail(),
            lignes,
            pieces,
            n.getDateCreation(),
            n.getDateMaj(),
            timeline,
            n.getStatutBudget(),
            n.getJustificationBudget(),
            n.getBudget() == null ? null : n.getBudget().getReference(),
            n.getCategorie(),
            n.getPaieMois(),
            n.getPaieAnnee(),
            n.getOrganismePaie(),
            n.getService() == null ? null : n.getService().getId(),
            n.getService() == null ? null : n.getService().getNom(),
            n.getService() == null ? null : n.getService().getResponsable(),
            n.getService() != null && n.getService().isActif(),
            n.getRetoursFonds().stream().map(RetourFondsResponse::from).toList(),
            n.getRetoursFonds().stream().anyMatch(r -> r.getStatut() == com.mbsc.finapp.domain.enums.StatutRetourFonds.EN_ATTENTE),
            n.getBudgetSecondaire() == null ? null : n.getBudgetSecondaire().getId(),
            n.getBudgetSecondaire() == null ? null : n.getBudgetSecondaire().getReference(),
            n.getBudgetSecondaire() == null ? null : n.getBudgetSecondaire().getIntitule(),
            n.isHorsBudget(),
            com.mbsc.finapp.service.ReimputationNote.noteLogistique(n)
        );
    }
}
