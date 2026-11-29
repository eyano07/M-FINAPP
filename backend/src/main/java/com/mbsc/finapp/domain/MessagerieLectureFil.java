package com.mbsc.finapp.domain;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/** Dernier message du fil général lu par un agent (V173), pour compter ses non-lus. */
@Entity
@Table(name = "messagerie_lectures_fil")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MessagerieLectureFil {

    @Id
    @Column(name = "utilisateur_id")
    private Long utilisateurId;

    @Column(name = "dernier_lu_id", nullable = false)
    @Builder.Default
    private long dernierLuId = 0;

    @Column(name = "lu_le", nullable = false)
    @Builder.Default
    private Instant luLe = Instant.now();
}
