package com.mbsc.finapp.domain;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;

/** Message de la messagerie interne (V173) : du fil général si {@code conversation} est nulle, sinon d'une conversation privée. */
@Entity
@Table(name = "messagerie_messages")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MessagerieMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Conversation privée ; nulle pour le fil général. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "conversation_id")
    private MessagerieConversation conversation;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "auteur_id")
    private User auteur;

    @Column(nullable = false, length = 4000)
    private String contenu;

    @CreationTimestamp
    @Column(name = "envoye_le", updatable = false)
    private Instant envoyeLe;
}
