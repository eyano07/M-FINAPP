package com.mbsc.finapp.dto.messagerie;

import com.mbsc.finapp.domain.User;

/** Agent mentionné dans un message (« @Prénom Nom »). */
public record MentionResponse(Long id, String nom) {
    public static MentionResponse from(User u) {
        return new MentionResponse(u.getId(), AgentResponse.nomAffiche(u));
    }
}
