package com.mbsc.finapp.dto.messagerie;

/** Conversation privée vue par l'un de ses participants : l'autre agent, le dernier message et ses non-lus. */
public record ConversationResponse(Long id, AgentResponse interlocuteur, MessageResponse dernierMessage, long nonLus) {
}
