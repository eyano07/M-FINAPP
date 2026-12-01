package com.mbsc.finapp.domain;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;

/** Membre d'un groupe de la messagerie (V176), avec le dernier message qu'il a lu pour compter ses non-lus. */
@Entity
@Table(name = "messagerie_groupe_membres")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MessagerieGroupeMembre {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "groupe_id")
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private MessagerieGroupe groupe;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "utilisateur_id")
    private User utilisateur;

    @Column(name = "dernier_lu_id", nullable = false)
    @Builder.Default
    private long dernierLu = 0;

    @CreationTimestamp
    @Column(name = "ajoute_le", updatable = false)
    private Instant ajouteLe;

    /** Avance la dernière lecture (jamais en arrière). */
    public void marquerLu(long messageId) {
        dernierLu = Math.max(dernierLu, messageId);
    }
}
