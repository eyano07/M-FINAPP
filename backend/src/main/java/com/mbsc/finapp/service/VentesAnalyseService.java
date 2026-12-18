package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.enums.TypeArticle;
import com.mbsc.finapp.dto.restaurant.AnalyseVentesResponse;
import com.mbsc.finapp.repository.VenteRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Set;

/**
 * Analyse des ventes du module Ventes (marchandises et services) : meilleures et moins bonnes ventes, marge par
 * article et par catégorie, tendance du chiffre d'affaires, sur une période choisie par l'écran. Même calcul que
 * l'analyse de la carte du restaurant ({@link RestaurantService#calculerAnalyse}) : le coût de chaque ligne est le
 * coût historique réellement sorti du stock à la vente (nul pour un service).
 */
@Service
@RequiredArgsConstructor
public class VentesAnalyseService {

    static final String LECTURE = "hasAnyRole('COMPTABLE', 'DFIN', 'DA', 'DG', 'ADMIN')";
    private static final Set<TypeArticle> TYPES = EnumSet.of(TypeArticle.MARCHANDISE, TypeArticle.SERVICE);

    private final VenteRepository venteRepository;
    private final RestaurantService restaurantService;

    @PreAuthorize(LECTURE)
    @Transactional(readOnly = true)
    public AnalyseVentesResponse analyser(LocalDate du, LocalDate au) {
        if (du == null || au == null || au.isBefore(du)) {
            throw new IllegalArgumentException("Période invalide : la date de fin précède la date de début.");
        }
        return restaurantService.calculerAnalyse(du, au, venteRepository.ligneVentesMarchandisesServicesPeriode(du, au),
            a -> TYPES.contains(a.getType()) && a.isActif());
    }
}
