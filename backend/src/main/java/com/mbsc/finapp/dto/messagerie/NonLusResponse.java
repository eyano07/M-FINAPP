package com.mbsc.finapp.dto.messagerie;

/** Non-lus de la messagerie interne (badge du menu) : fil général, conversations privées et total. */
public record NonLusResponse(long fil, long prives, long total) {
}
