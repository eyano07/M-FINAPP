package com.mbsc.finapp.dto.messagerie;

import java.util.List;

/** Liste de gauche de la messagerie : le fil général (dernier message, non-lus) puis les conversations privées. */
public record MessagerieResumeResponse(MessageResponse dernierMessageFil, long nonLusFil,
                                       List<ConversationResponse> conversations) {
}
