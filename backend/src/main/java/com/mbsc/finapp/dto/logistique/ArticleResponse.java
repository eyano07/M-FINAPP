package com.mbsc.finapp.dto.logistique;

import com.mbsc.finapp.domain.Article;
import com.mbsc.finapp.domain.enums.TypeArticle;

import java.math.BigDecimal;

/**
 * @param vendable true si l'article peut figurer sur une vente
 *                 (actif, prix de vente et compte de produit renseignes).
 */
public record ArticleResponse(
    Long id,
    String code,
    String libelle,
    String uniteMesure,
    TypeArticle type,
    String categorie,
    String societe,
    Long entrepotId,
    String entrepotNom,
    String compteStockNumero,
    String compteChargeNumero,
    String compteProduitNumero,
    String compteAchatNumero,
    BigDecimal prixVente,
    BigDecimal prixAchat,
    boolean minerais,
    boolean soumisTva,
    BigDecimal stockMin,
    boolean actif,
    boolean vendable,
    /** BOISSON seulement : sans consigne (pas de casier ni de vides, V134). */
    boolean sansConsigne,
    /** Fournisseur habituel (V171), facultatif. */
    Long fournisseurId,
    String fournisseurNom,
    /** Intitulés des comptes de l'article, pour sa fiche de détail (18/12/2026). */
    String compteStockLibelle,
    String compteChargeLibelle,
    String compteProduitLibelle,
    String compteAchatLibelle
) {
    public static ArticleResponse from(Article a) {
        var entrepot = a.getEntrepot();
        return new ArticleResponse(
            a.getId(),
            a.getCode(),
            a.getLibelle(),
            a.getUniteMesure(),
            a.getType(),
            a.getCategorie(),
            a.getSociete(),
            entrepot == null ? null : entrepot.getId(),
            entrepot == null ? null : entrepot.getNom(),
            a.getCompteStock() == null ? null : a.getCompteStock().getNumero(),
            a.getCompteCharge() == null ? null : a.getCompteCharge().getNumero(),
            a.getCompteProduit() == null ? null : a.getCompteProduit().getNumero(),
            a.getCompteAchat() == null ? null : a.getCompteAchat().getNumero(),
            a.getPrixVente(),
            a.getPrixAchat(),
            a.isMinerais(),
            a.isSoumisTva(),
            a.getStockMin(),
            a.isActif(),
            a.estVendable(),
            a.isSansConsigne(),
            a.getFournisseur() == null ? null : a.getFournisseur().getId(),
            a.getFournisseur() == null ? null : a.getFournisseur().getNom(),
            a.getCompteStock() == null ? null : a.getCompteStock().getLibelle(),
            a.getCompteCharge() == null ? null : a.getCompteCharge().getLibelle(),
            a.getCompteProduit() == null ? null : a.getCompteProduit().getLibelle(),
            a.getCompteAchat() == null ? null : a.getCompteAchat().getLibelle()
        );
    }
}
