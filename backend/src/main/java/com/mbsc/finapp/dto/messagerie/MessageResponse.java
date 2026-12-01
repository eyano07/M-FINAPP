package com.mbsc.finapp.dto.messagerie;

import com.mbsc.finapp.domain.MessagerieMessage;
import com.mbsc.finapp.domain.User;

import java.time.Instant;
import java.util.List;

/** Message de la messagerie interne, avec son auteur (nom affiché et fonction) et les agents qu'il mentionne. */
public record MessageResponse(
    Long id,
    Long auteurId,
    String auteurNom,
    String auteurFonction,
    String contenu,
    Instant envoyeLe,
    List<MentionResponse> mentions
) {
    public static MessageResponse from(MessagerieMessage m) {
        User a = m.getAuteur();
        List<MentionResponse> mentions = m.getMentions() == null ? List.of()
            : m.getMentions().stream().map(MentionResponse::from).toList();
        return new MessageResponse(m.getId(), a.getId(), AgentResponse.nomAffiche(a), a.getFonction(), m.getContenu(),
            m.getEnvoyeLe(), mentions);
    }
}
