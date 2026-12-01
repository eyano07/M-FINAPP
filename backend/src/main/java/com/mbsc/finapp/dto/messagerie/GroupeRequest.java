package com.mbsc.finapp.dto.messagerie;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

/** Création ou modification d'un groupe : nom, objectif et membres (le créateur en fait toujours partie). */
public record GroupeRequest(
    @NotBlank(message = "Donnez un nom au groupe.")
    @Size(max = 120, message = "Le nom du groupe dépasse 120 caractères.")
    String nom,
    @NotBlank(message = "Donnez l'objectif du groupe.")
    @Size(max = 1000, message = "L'objectif dépasse 1 000 caractères.")
    String objectif,
    @NotEmpty(message = "Choisissez au moins un membre.")
    @Size(max = 500, message = "Trop de membres.")
    List<Long> membres
) {
}
