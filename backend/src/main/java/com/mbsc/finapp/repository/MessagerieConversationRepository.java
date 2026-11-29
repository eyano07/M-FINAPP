package com.mbsc.finapp.repository;

import com.mbsc.finapp.domain.MessagerieConversation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface MessagerieConversationRepository extends JpaRepository<MessagerieConversation, Long> {

    /** Conversation d'une paire, les identifiants donnés dans l'ordre ({@code a < b}). */
    Optional<MessagerieConversation> findByUtilisateurAIdAndUtilisateurBId(Long a, Long b);

    /** Conversations de cet agent, la plus récemment active en premier. */
    @Query("SELECT c FROM MessagerieConversation c JOIN FETCH c.utilisateurA JOIN FETCH c.utilisateurB "
        + "WHERE c.utilisateurA.id = :moi OR c.utilisateurB.id = :moi "
        + "ORDER BY c.dateDernierMessage DESC NULLS LAST, c.id DESC")
    List<MessagerieConversation> mesConversations(@Param("moi") Long moi);
}
