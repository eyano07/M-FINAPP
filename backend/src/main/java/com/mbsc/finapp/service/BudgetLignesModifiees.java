package com.mbsc.finapp.service;

/**
 * Événement (03/12/2026) : les lignes d'un budget viennent de changer (modification du brouillon, simulation appliquée).
 * Le budget d'un projet reporte alors ses montants sur la liste des besoins du projet.
 */
public record BudgetLignesModifiees(Long budgetId) {
}
