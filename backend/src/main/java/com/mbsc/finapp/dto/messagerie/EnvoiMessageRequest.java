package com.mbsc.finapp.dto.messagerie;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Message à envoyer : texte seul, 4 000 caractères au plus, et les agents mentionnés (« @Prénom Nom », fil général et
 * groupes ; le serveur ne garde que les participants dont la mention figure encore dans le texte).
 */
public record EnvoiMessageRequest(
    @NotBlank(message = "Le message est vide.")
    @Size(max = 4000, message = "Le message dépasse 4 000 caractères.")
    String contenu,
    @Size(max = 50, message = "Trop de mentions dans un même message.")
    List<Long> mentions
) {
    public EnvoiMessageRequest(String contenu) {
        this(contenu, null);
    }

    public List<Long> mentionsOuVide() {
        return mentions == null ? List.of() : mentions;
    }
}
