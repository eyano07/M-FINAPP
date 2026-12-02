package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.LigneNoteFrais;
import com.mbsc.finapp.domain.NoteFrais;

/**
 * Notification « Note payée » au créateur d'une note (caisse, banque, mobile money). Pour un achat (consommables, stock,
 * restaurant), elle précise que les quantités achetées sont entrées en stock (02/12/2026).
 */
public final class MessagePaiementNote {

    private MessagePaiementNote() {
    }

    public static String titre(NoteFrais note) {
        return estAchat(note) ? "Achat payé" : "Note payée";
    }

    public static String message(NoteFrais note, String numeroRecu, String moyen) {
        String base = note.getReference() + " — " + note.getObjet() + " : payée " + moyen
            + (numeroRecu == null ? "" : " (reçu " + numeroRecu + ")");
        return estAchat(note) ? base + ". Les quantités achetées sont entrées en stock." : base + ".";
    }

    private static boolean estAchat(NoteFrais note) {
        return note.getLignes() != null && note.getLignes().stream().anyMatch(LigneNoteFrais::isAchatMarchandise);
    }
}
