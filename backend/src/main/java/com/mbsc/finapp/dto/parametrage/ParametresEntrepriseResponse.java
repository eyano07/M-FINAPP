package com.mbsc.finapp.dto.parametrage;

import com.mbsc.finapp.domain.ParametresEntreprise;
import com.mbsc.finapp.domain.enums.ModeleEntete;

public record ParametresEntrepriseResponse(
    String nom,
    String nomComplet,
    String slogan,
    String adresse,
    String telephone,
    String email,
    String rccm,
    String idNat,
    String nif,
    String logoUrl,
    String couleurPrimaire,
    /** Modèle de papier à en-tête des documents imprimés et PDF. */
    ModeleEntete modeleEntete,
    /** Régime de TVA de l'entreprise (factures : mention « TVA non applicable » si non assujettie). */
    boolean assujettiTva,
    /** Adresse du serveur pour les applications Android : QR de la page « À propos ». */
    String adresseServeur,
    /** Préfixe des matricules des agents (ex. ABC → ABC-001) ; null tant que l'administrateur ne l'a pas défini. */
    String prefixeMatricule
) {
    public static ParametresEntrepriseResponse from(ParametresEntreprise p) {
        // Parametre de cache-busting (?v=...) : sans lui, le navigateur
        // continuerait de servir l'ancien logo depuis son cache apres un
        // remplacement, l'URL etant sinon toujours la meme.
        String logoUrl = p.getLogoCheminStockage() != null
            ? "/parametres/logo?v=" + (p.getDateMaj() != null ? p.getDateMaj().toEpochMilli() : 0)
            : null;
        return new ParametresEntrepriseResponse(
            p.getNom(), p.getNomComplet(), p.getSlogan(), p.getAdresse(), p.getTelephone(),
            p.getEmail(), p.getRccm(), p.getIdNat(), p.getNif(), logoUrl, p.getCouleurPrimaire(), p.getModeleEntete(),
            p.isAssujettiTva(), p.getAdresseServeur(), p.getPrefixeMatricule());
    }
}
