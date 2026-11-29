package com.mbsc.finapp.dto.messagerie;

import com.mbsc.finapp.domain.User;
import org.springframework.util.StringUtils;

/** Agent de la messagerie interne : interlocuteur possible ou participant d'une conversation. */
public record AgentResponse(Long id, String nom, String fonction, boolean actif) {

    public static AgentResponse from(User u) {
        return new AgentResponse(u.getId(), nomAffiche(u), u.getFonction(), u.isActif());
    }

    /** « Prénom Nom », à défaut l'identifiant de connexion. */
    public static String nomAffiche(User u) {
        String nom = ((u.getPrenom() == null ? "" : u.getPrenom()) + " " + (u.getNom() == null ? "" : u.getNom())).strip();
        return StringUtils.hasText(nom) ? nom : u.getEmail();
    }
}
