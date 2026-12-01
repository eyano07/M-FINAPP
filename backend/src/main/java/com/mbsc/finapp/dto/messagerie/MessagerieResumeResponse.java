package com.mbsc.finapp.dto.messagerie;

import java.util.List;

/**
 * Liste de gauche de la messagerie : le fil général (dernier message, non-lus), les groupes dont l'agent est membre,
 * puis ses conversations privées ; {@code peutCreerGroupe} pour le DFIN et le DA.
 */
public record MessagerieResumeResponse(MessageResponse dernierMessageFil, long nonLusFil,
                                       List<ConversationResponse> conversations,
                                       List<GroupeResumeResponse> groupes, boolean peutCreerGroupe) {
}
