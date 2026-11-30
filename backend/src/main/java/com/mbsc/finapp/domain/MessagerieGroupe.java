package com.mbsc.finapp.domain;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Groupe de discussion de la messagerie interne (V176), créé par le DFIN ou le DA : un nom, un objectif et des membres
 * choisis. Seuls ses membres le voient, lisent ses messages et y écrivent.
 */
@Entity
@Table(name = "messagerie_groupes")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MessagerieGroupe {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 120)
    private String nom;

    @Column(nullable = false, length = 1000)
    private String objectif;

    /** Créateur (nul si son compte a été supprimé depuis). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "createur_id")
    private User createur;

    @Column(name = "date_dernier_message")
    private Instant dateDernierMessage;

    @CreationTimestamp
    @Column(name = "cree_le", updatable = false)
    private Instant creeLe;

    @OneToMany(mappedBy = "groupe", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private List<MessagerieGroupeMembre> membres = new ArrayList<>();

    /** Le membre correspondant à cet agent, s'il fait partie du groupe. */
    public java.util.Optional<MessagerieGroupeMembre> membre(Long utilisateurId) {
        return membres.stream().filter(m -> m.getUtilisateur().getId().equals(utilisateurId)).findFirst();
    }

    public boolean estMembre(Long utilisateurId) {
        return utilisateurId != null && membre(utilisateurId).isPresent();
    }
}
