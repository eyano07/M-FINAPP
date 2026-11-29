package com.mbsc.finapp.dto.messagerie;

import com.mbsc.finapp.domain.MessagerieMessage;
import com.mbsc.finapp.domain.User;

import java.time.Instant;

/** Message de la messagerie interne, avec son auteur (nom affiché et fonction). */
public record MessageResponse(
    Long id,
    Long auteurId,
    String auteurNom,
    String auteurFonction,
    String contenu,
    Instant envoyeLe
) {
    public static MessageResponse from(MessagerieMessage m) {
        User a = m.getAuteur();
        return new MessageResponse(m.getId(), a.getId(), AgentResponse.nomAffiche(a), a.getFonction(), m.getContenu(),
            m.getEnvoyeLe());
    }
}
