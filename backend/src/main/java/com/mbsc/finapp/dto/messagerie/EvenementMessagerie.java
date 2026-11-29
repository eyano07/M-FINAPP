package com.mbsc.finapp.dto.messagerie;

/**
 * Événement temps réel {@code messagerie} envoyé sur le flux des notifications : un nouveau message du fil général
 * ({@code avecId} nul) ou d'une conversation privée ({@code avecId} = l'autre participant, vu par le destinataire).
 */
public record EvenementMessagerie(String canal, Long avecId, MessageResponse message) {
    public static final String FIL = "FIL";
    public static final String PRIVE = "PRIVE";
}
