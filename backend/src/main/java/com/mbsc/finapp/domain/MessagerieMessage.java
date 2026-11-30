package com.mbsc.finapp.domain;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Message de la messagerie interne (V173) : d'une conversation privée, d'un groupe (V176), ou du fil général si les deux
 * sont nuls. Il peut mentionner des agents (« @Prénom Nom », V176).
 */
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

    /** Groupe de discussion ; nul hors groupe. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "groupe_id")
    private MessagerieGroupe groupe;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "auteur_id")
    private User auteur;

    @Column(nullable = false, length = 4000)
    private String contenu;

    @CreationTimestamp
    @Column(name = "envoye_le", updatable = false)
    private Instant envoyeLe;

    /** Agents mentionnés dans le message (« @Prénom Nom »). */
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "messagerie_mentions",
        joinColumns = @JoinColumn(name = "message_id"),
        inverseJoinColumns = @JoinColumn(name = "utilisateur_id"))
    @org.hibernate.annotations.BatchSize(size = 100)
    @Builder.Default
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private Set<User> mentions = new LinkedHashSet<>();
}
