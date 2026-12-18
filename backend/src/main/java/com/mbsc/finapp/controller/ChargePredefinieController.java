package com.mbsc.finapp.controller;

import com.mbsc.finapp.service.ChargePredefinieService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Charges préconfigurées des notes de frais (18/12/2026) : liste pour la saisie, gestion par le DFIN et l'administrateur. */
@RestController
@RequestMapping("/notes-frais/charges-predefinies")
@RequiredArgsConstructor
public class ChargePredefinieController {

    private final ChargePredefinieService service;

    /** Charges actives ; {@code toutes=true} (DFIN, administrateur) : désactivées comprises. */
    @GetMapping
    public List<ChargePredefinieService.Charge> lister(@RequestParam(defaultValue = "false") boolean toutes) {
        return toutes ? service.toutes() : service.actives();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ChargePredefinieService.Charge creer(@Valid @RequestBody ChargePredefinieService.ChargeRequest r) {
        return service.creer(r);
    }

    @PutMapping("/{id}")
    public ChargePredefinieService.Charge modifier(@PathVariable Long id, @Valid @RequestBody ChargePredefinieService.ChargeRequest r) {
        return service.modifier(id, r);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimer(@PathVariable Long id) {
        service.supprimer(id);
    }
}
