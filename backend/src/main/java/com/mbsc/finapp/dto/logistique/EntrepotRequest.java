package com.mbsc.finapp.dto.logistique;

import jakarta.validation.constraints.NotBlank;

public record EntrepotRequest(
    /** Vide à la création : le code est généré (ENT-0001, ENT-0002...) ; inchangé en modification s'il est vide. */
    String code,
    @NotBlank String nom,
    String localisation,
    Boolean actif
) {}
