package com.mbsc.finapp.repository;

import com.mbsc.finapp.domain.MessagerieGroupe;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface MessagerieGroupeRepository extends JpaRepository<MessagerieGroupe, Long> {

    /** Groupes dont cet agent est membre, le plus récemment actif en premier. */
    @Query("SELECT g FROM MessagerieGroupe g WHERE EXISTS (SELECT 1 FROM MessagerieGroupeMembre gm "
        + "WHERE gm.groupe = g AND gm.utilisateur.id = :moi) "
        + "ORDER BY COALESCE(g.dateDernierMessage, g.creeLe) DESC, g.id DESC")
    List<MessagerieGroupe> mesGroupes(@Param("moi") Long moi);
}
