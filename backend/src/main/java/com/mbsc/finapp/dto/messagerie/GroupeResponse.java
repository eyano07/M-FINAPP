package com.mbsc.finapp.dto.messagerie;

import java.time.Instant;
import java.util.List;

/**
 * Groupe de discussion ouvert : nom, objectif, créateur et membres ; {@code modifiable} si l'agent connecté peut en
 * changer le nom, l'objectif et les membres ou le supprimer (son créateur, ou un DFIN ou DA membre du groupe).
 */
public record GroupeResponse(Long id, String nom, String objectif, AgentResponse createur, Instant creeLe,
                             List<AgentResponse> membres, boolean modifiable) {
}
