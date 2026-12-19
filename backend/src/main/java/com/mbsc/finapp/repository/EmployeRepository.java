package com.mbsc.finapp.repository;

import com.mbsc.finapp.domain.Employe;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface EmployeRepository extends JpaRepository<Employe, Long> {

    Optional<Employe> findByMatricule(String matricule);

    boolean existsByMatricule(String matricule);

    List<Employe> findByActifTrueOrderByNomComplet();

    /** Effectif : employés actifs (tranche du taux INPP). */
    long countByActifTrue();

    List<Employe> findByConformeAndActifTrueOrderByNomComplet(boolean conforme);


    @Query("""
        SELECT e FROM Employe e
        WHERE e.actif = true
          AND (LOWER(e.nomComplet) LIKE LOWER(CONCAT('%', :recherche, '%'))
               OR LOWER(e.matricule) LIKE LOWER(CONCAT('%', :recherche, '%')))
        ORDER BY e.nomComplet
        """)
    List<Employe> rechercher(String recherche);

    /** Plus grand suffixe numerique deja utilise dans un matricule "PREFIXE-NNN" (0 si aucun). */
    @Query(value = "SELECT COALESCE(MAX(CAST(SUBSTRING(matricule FROM '-(\\d+)$') AS INTEGER)), 0) " +
        "FROM drh_employes WHERE matricule ~ ('^' || :prefixe || '-\\d+$')", nativeQuery = true)
    int dernierSuffixeMatricule(@org.springframework.data.repository.query.Param("prefixe") String prefixe);
}
