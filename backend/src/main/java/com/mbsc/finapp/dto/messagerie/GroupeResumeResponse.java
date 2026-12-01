package com.mbsc.finapp.dto.messagerie;

/** Groupe vu dans la liste de gauche : nom, objectif, nombre de membres, dernier message et non-lus de l'agent. */
public record GroupeResumeResponse(Long id, String nom, String objectif, int nombreMembres,
                                   MessageResponse dernierMessage, long nonLus) {
}
