package com.mbsc.finapp.domain;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;

/**
 * Conversation privée de la messagerie interne (V173) entre deux agents, rangés dans l'ordre de leurs identifiants
 * ({@code utilisateurA} a le plus petit) : une seule conversation par paire. Chacun garde l'identifiant du dernier
 * message qu'il a lu, pour compter ses non-lus. Seuls ses deux participants la voient.
 */
@Entity
@Table(name = "messagerie_conversations")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MessagerieConversation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "utilisateur_a_id")
    private User utilisateurA;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "utilisateur_b_id")
    private User utilisateurB;

    @Column(name = "dernier_lu_a_id", nullable = false)
    @Builder.Default
    private long dernierLuA = 0;

    @Column(name = "dernier_lu_b_id", nullable = false)
    @Builder.Default
    private long dernierLuB = 0;

    @Column(name = "date_dernier_message")
    private Instant dateDernierMessage;

    @CreationTimestamp
    @Column(name = "cree_le", updatable = false)
    private Instant creeLe;

    /** Vrai si cet agent est l'un des deux participants. */
    public boolean concerne(Long utilisateurId) {
        return utilisateurId != null
            && (utilisateurId.equals(utilisateurA.getId()) || utilisateurId.equals(utilisateurB.getId()));
    }

    /** L'autre participant, vu par {@code utilisateurId}. */
    public User interlocuteur(Long utilisateurId) {
        return utilisateurA.getId().equals(utilisateurId) ? utilisateurB : utilisateurA;
    }

    public long dernierLuPar(Long utilisateurId) {
        return utilisateurA.getId().equals(utilisateurId) ? dernierLuA : dernierLuB;
    }

    /** Avance la dernière lecture de ce participant (jamais en arrière). */
    public void marquerLuPar(Long utilisateurId, long messageId) {
        if (utilisateurA.getId().equals(utilisateurId)) {
            dernierLuA = Math.max(dernierLuA, messageId);
        } else if (utilisateurB.getId().equals(utilisateurId)) {
            dernierLuB = Math.max(dernierLuB, messageId);
        }
    }
}
