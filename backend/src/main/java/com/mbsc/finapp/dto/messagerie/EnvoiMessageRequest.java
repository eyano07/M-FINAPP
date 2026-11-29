package com.mbsc.finapp.dto.messagerie;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Message à envoyer : texte seul, 4 000 caractères au plus. */
public record EnvoiMessageRequest(
    @NotBlank(message = "Le message est vide.")
    @Size(max = 4000, message = "Le message dépasse 4 000 caractères.")
    String contenu
) {
}
