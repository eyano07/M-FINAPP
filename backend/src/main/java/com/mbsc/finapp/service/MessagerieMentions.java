package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.User;
import com.mbsc.finapp.domain.enums.TypeNotification;
import com.mbsc.finapp.dto.messagerie.AgentResponse;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Mentions « @Prénom Nom » de la messagerie interne (V176), comme sur WhatsApp : l'écran propose les participants dès
 * que l'on tape « @ » et envoie leurs identifiants avec le message. Le serveur ne garde que les participants de la
 * conversation (tous les agents actifs pour le fil général, les membres pour un groupe), jamais l'auteur, et seulement
 * si « @Leur nom » figure encore dans le texte (mention effacée avant l'envoi). Chaque agent mentionné reçoit une
 * notification à son nom, même s'il en a déjà une non lue pour cette conversation.
 */
final class MessagerieMentions {

    private MessagerieMentions() {
    }

    static Set<User> retenir(Collection<Long> demandes, Collection<User> participants, Long auteurId, String texte) {
        if (demandes == null || demandes.isEmpty()) return new LinkedHashSet<>();
        Map<Long, User> parId = participants.stream()
            .collect(Collectors.toMap(User::getId, Function.identity(), (a, b) -> a));
        String bas = texte.toLowerCase(Locale.ROOT);
        Set<User> retenus = new LinkedHashSet<>();
        for (Long id : demandes) {
            User u = id == null ? null : parId.get(id);
            if (u == null || u.getId().equals(auteurId)) continue;
            if (bas.contains("@" + AgentResponse.nomAffiche(u).toLowerCase(Locale.ROOT))) retenus.add(u);
        }
        return retenus;
    }

    /** Une notification par agent mentionné : « Alice Mbuyi vous a mentionné <où> ». */
    static void notifier(NotificationService notifications, Collection<User> mentionnes, User auteur, String ou,
                         String contenu, String lien) {
        String titre = AgentResponse.nomAffiche(auteur) + " vous a mentionné " + ou;
        for (User u : mentionnes) {
            notifications.notifierUtilisateur(u, TypeNotification.MESSAGE, titre, MessagerieService.apercu(contenu), lien, null);
        }
    }
}
