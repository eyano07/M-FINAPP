package com.mbsc.finapp.controller;

import com.mbsc.finapp.domain.enums.OrganismePaie;
import com.mbsc.finapp.service.CotisationsEtatService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Données propres au tableau de bord. Hors du préfixe /drh : les panneaux des cotisations à l'État sont lus par le
 * DFIN, le DA, le comptable, le DG et l'administrateur, qui n'ont pas forcément de droits sur le module Paie ; le
 * service vérifie lui-même les rôles et que le module Paie est actif.
 */
@RestController
@RequestMapping("/tableau-de-bord")
@RequiredArgsConstructor
public class TableauDeBordController {

    private final CotisationsEtatService cotisationsEtat;

    /** Panneaux IPR, INSS (CNSS) et INPP que l'administrateur a choisi d'afficher. */
    @GetMapping("/cotisations-etat")
    public List<CotisationsEtatService.Panneau> cotisationsEtat() {
        return cotisationsEtat.panneaux();
    }

    /** Mode « Fiscalité fixe » : crée et soumet la note de versement d'un mois pour une institution (IPR, CNSS, INPP). */
    @PostMapping("/cotisations-etat/{organisme}/{annee}/{mois}/note")
    public List<CotisationsEtatService.Panneau> creerNoteFixe(@PathVariable OrganismePaie organisme,
                                                              @PathVariable int annee, @PathVariable int mois) {
        return cotisationsEtat.creerNoteFixe(organisme, mois, annee);
    }
}
