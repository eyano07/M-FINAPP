package com.mbsc.finapp.repository;

import com.mbsc.finapp.domain.Budget;
import com.mbsc.finapp.domain.enums.StatutBudget;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BudgetRepository extends JpaRepository<Budget, Long> {

    List<Budget> findByStatut(StatutBudget statut);

    /** Révisions d'un budget (budgets dont il est la version précédente). */
    List<Budget> findByRevisionDe_Id(Long revisionDeId);

    List<Budget> findByExercice(Integer exercice);

    @EntityGraph(attributePaths = {"lignes", "lignes.compte", "lignes.service", "elaborePar", "approuvePar"})
    Optional<Budget> findWithLignesById(Long id);

    List<Budget> findAllByOrderByExerciceDescDateCreationDesc();

    /**
     * Budgets d'un exercice dans un statut. En execution, ils ne couvrent jamais un meme mois (regle du service
     * et contrainte d'exclusion ex_budgets_un_en_execution_par_mois, V122) : un budget annuel, ou plusieurs
     * budgets de periodes disjointes (mois, trimestres, semestres).
     */
    @EntityGraph(attributePaths = {"lignes", "lignes.compte", "lignes.service"})
    List<Budget> findByExerciceAndStatut(Integer exercice, StatutBudget statut);

    boolean existsByRevisionDeId(Long budgetId);

    /** Simulations de budgets soumis (V175), les plus recentes d'abord. */
    List<Budget> findBySimulationDeIsNotNullOrderByDateCreationDesc();

    Optional<Budget> findFirstBySimulationDe_Id(Long budgetId);

    /**
     * Budget d'un projet supprimé (brouillon ou rejeté) : le projet revient « envoyé au comptable », sans budget, pour que le
     * comptable recrée le budget et que la logistique puisse encore corriger ses besoins.
     */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true)
    @org.springframework.data.jpa.repository.Query(nativeQuery = true, value =
        "update projets set budget_id = null, statut = 'ENVOYE', budgete_le = null where budget_id = :budgetId")
    int detacherDesProjets(@org.springframework.data.repository.query.Param("budgetId") Long budgetId);

    /** Budget d'un projet (03/12/2026) : un projet est rattaché à ce budget (sa version initiale). */
    @org.springframework.data.jpa.repository.Query(nativeQuery = true, value =
        "select exists (select 1 from projets where budget_id = :budgetId)")
    boolean estBudgetDeProjet(@org.springframework.data.repository.query.Param("budgetId") Long budgetId);
}
