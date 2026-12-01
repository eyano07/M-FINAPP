package com.mbsc.finapp.repository;

import com.mbsc.finapp.domain.MessagerieMessage;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface MessagerieMessageRepository extends JpaRepository<MessagerieMessage, Long> {

    // --- Fil général ---------------------------------------------------------------------------------------------

    /** Messages du fil général d'identifiant strictement compris entre {@code apres} et {@code avant}, du plus récent au plus ancien. */
    @Query("SELECT m FROM MessagerieMessage m JOIN FETCH m.auteur WHERE m.conversation IS NULL AND m.groupe IS NULL "
        + "AND m.id > :apres AND m.id < :avant ORDER BY m.id DESC")
    List<MessagerieMessage> fil(@Param("apres") long apres, @Param("avant") long avant, Pageable page);

    @Query("SELECT COALESCE(MAX(m.id), 0) FROM MessagerieMessage m WHERE m.conversation IS NULL AND m.groupe IS NULL")
    long dernierIdFil();

    /** Non-lus du fil général : messages des autres agents arrivés après sa dernière lecture. */
    @Query("SELECT COUNT(m) FROM MessagerieMessage m WHERE m.conversation IS NULL AND m.groupe IS NULL AND m.id > :dernierLu AND m.auteur.id <> :moi")
    long nonLusFil(@Param("moi") Long moi, @Param("dernierLu") long dernierLu);

    // --- Conversations privées -----------------------------------------------------------------------------------

    @Query("SELECT m FROM MessagerieMessage m JOIN FETCH m.auteur WHERE m.conversation.id = :conversation "
        + "AND m.id > :apres AND m.id < :avant ORDER BY m.id DESC")
    List<MessagerieMessage> conversation(@Param("conversation") Long conversation, @Param("apres") long apres,
                                         @Param("avant") long avant, Pageable page);

    @Query("SELECT COALESCE(MAX(m.id), 0) FROM MessagerieMessage m WHERE m.conversation.id = :conversation")
    long dernierIdConversation(@Param("conversation") Long conversation);

    /**
     * Non-lus de cet agent par conversation privée : [identifiant de la conversation, nombre], pour les seules
     * conversations qui en ont. Ses propres messages ne comptent jamais.
     */
    @Query("SELECT c.id, COUNT(m) FROM MessagerieMessage m JOIN m.conversation c WHERE m.auteur.id <> :moi AND ("
        + "(c.utilisateurA.id = :moi AND m.id > c.dernierLuA) OR (c.utilisateurB.id = :moi AND m.id > c.dernierLuB)) "
        + "GROUP BY c.id")
    List<Object[]> nonLusParConversation(@Param("moi") Long moi);

    /** Dernier message de chacune de ces conversations (aperçu de la liste). */
    @Query("SELECT m FROM MessagerieMessage m JOIN FETCH m.auteur WHERE m.id IN ("
        + "SELECT MAX(m2.id) FROM MessagerieMessage m2 WHERE m2.conversation.id IN :conversations GROUP BY m2.conversation.id)")
    List<MessagerieMessage> derniersMessages(@Param("conversations") Collection<Long> conversations);

    /** Dernier message du fil général (aperçu de la liste). */
    @Query("SELECT m FROM MessagerieMessage m JOIN FETCH m.auteur WHERE m.conversation IS NULL AND m.groupe IS NULL ORDER BY m.id DESC")
    List<MessagerieMessage> derniersDuFil(Pageable page);

    // --- Groupes --------------------------------------------------------------------------------------------------

    @Query("SELECT m FROM MessagerieMessage m JOIN FETCH m.auteur WHERE m.groupe.id = :groupe "
        + "AND m.id > :apres AND m.id < :avant ORDER BY m.id DESC")
    List<MessagerieMessage> groupe(@Param("groupe") Long groupe, @Param("apres") long apres,
                                   @Param("avant") long avant, Pageable page);

    @Query("SELECT COALESCE(MAX(m.id), 0) FROM MessagerieMessage m WHERE m.groupe.id = :groupe")
    long dernierIdGroupe(@Param("groupe") Long groupe);

    /** Non-lus de cet agent par groupe dont il est membre : [identifiant du groupe, nombre]. */
    @Query("SELECT g.id, COUNT(m) FROM MessagerieMessage m JOIN m.groupe g, MessagerieGroupeMembre gm "
        + "WHERE gm.groupe = g AND gm.utilisateur.id = :moi AND m.id > gm.dernierLu AND m.auteur.id <> :moi "
        + "GROUP BY g.id")
    List<Object[]> nonLusParGroupe(@Param("moi") Long moi);

    /** Dernier message de chacun de ces groupes (aperçu de la liste). */
    @Query("SELECT m FROM MessagerieMessage m JOIN FETCH m.auteur WHERE m.id IN ("
        + "SELECT MAX(m2.id) FROM MessagerieMessage m2 WHERE m2.groupe.id IN :groupes GROUP BY m2.groupe.id)")
    List<MessagerieMessage> derniersMessagesGroupes(@Param("groupes") Collection<Long> groupes);
}
