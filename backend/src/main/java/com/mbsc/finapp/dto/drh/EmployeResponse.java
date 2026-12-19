package com.mbsc.finapp.dto.drh;

import com.mbsc.finapp.domain.Employe;
import com.mbsc.finapp.domain.enums.SituationFamiliale;

import java.math.BigDecimal;
import java.time.LocalDate;

public record EmployeResponse(
    Long id,
    String matricule,
    String nomComplet,
    String categorie,
    String poste,
    String affectation,
    String email,
    String telephone,
    LocalDate dateEmbauche,
    LocalDate dateNaissance,
    BigDecimal salaireBaseUsd,
    SituationFamiliale situationFamiliale,
    Integer nombreEnfants,
    String diplome,
    Integer ancienneteAnnees,
    BigDecimal rendementPct,
    boolean conforme,
    boolean superviseur,
    boolean expatrie,
    boolean actif,
    String compteRemuneration,
    String comptePret,
    /** Compte d'avances de l'agent sous 4211 (audit DRH du 15/11/2026, D-06). */
    String compteAvance,
    /** Une photo d'identité est enregistrée (servie par GET /drh/employes/{id}/photo). */
    boolean aPhoto,
    /** Compte utilisateur rattaché à l'agent (null = aucun). */
    Long utilisateurId
) {
    public static EmployeResponse from(Employe e) {
        return new EmployeResponse(
            e.getId(), e.getMatricule(), e.getNomComplet(), e.getCategorie(), e.getPoste(), e.getAffectation(),
            e.getEmail(), e.getTelephone(), e.getDateEmbauche(), e.getDateNaissance(), e.getSalaireBaseUsd(),
            e.getSituationFamiliale(), e.getNombreEnfants(), e.getDiplome(), e.getAncienneteAnnees(),
            e.getRendementPct(), e.isConforme(), e.isSuperviseur(), e.isExpatrie(), e.isActif(),
            e.getCompteRemuneration(), e.getComptePret(), e.getCompteAvance(), e.getPhotoCheminStockage() != null, e.getUtilisateurId());
    }
}
