package com.mbsc.finapp.service;

/**
 * Événement (02/12/2026) : un budget vient de passer en exécution, éventuellement en remplaçant le budget qu'il révise
 * ({@code remplaceId}). Les notes de frais encore en cours sur sa période sont recontrôlées sur ce budget.
 */
public record BudgetMisEnExecution(Long budgetId, Long remplaceId) {
}
