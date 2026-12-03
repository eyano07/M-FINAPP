package com.mbsc.finapp.controller;

import com.mbsc.finapp.dto.caisse.AchatMarchandiseRequest;
import com.mbsc.finapp.dto.caisse.ReglementCamionsRequest;
import com.mbsc.finapp.domain.enums.Devise;
import com.mbsc.finapp.domain.enums.PeriodeRapport;
import com.mbsc.finapp.dto.caisse.EcritureResponse;
import com.mbsc.finapp.dto.caisse.RapportCaisseResponse;
import com.mbsc.finapp.dto.caisse.LigneBalanceResponse;
import com.mbsc.finapp.dto.caisse.TransactionCaisseRequest;
import com.mbsc.finapp.dto.caisse.TransactionCaisseResponse;
import com.mbsc.finapp.dto.comptabilite.LivreJournalResponse;
import com.mbsc.finapp.domain.enums.StatutRetourFonds;
import com.mbsc.finapp.dto.notes.RefusRetourFondsRequest;
import com.mbsc.finapp.dto.notes.RetourFondsResponse;
import com.mbsc.finapp.service.CaisseService;
import com.mbsc.finapp.service.RapportCaisseService;
import com.mbsc.finapp.service.RetourFondsService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * API REST du module Caisse : operations, paiement des notes, Grand Livre et balance.
 */
@RestController
@RequestMapping("/caisse")
@RequiredArgsConstructor
public class CaisseController {

    private final CaisseService service;
    private final com.mbsc.finapp.service.VirementInterneService virements;
    private final RetourFondsService retourFonds;
    private final RapportCaisseService rapportCaisse;

    @PostMapping("/transactions")
    @ResponseStatus(HttpStatus.CREATED)
    public TransactionCaisseResponse enregistrer(@Valid @RequestBody TransactionCaisseRequest req) {
        return service.enregistrer(req);
    }

    /** Virement interne banque -> caisse ou caisse -> banque, par le compte 585 (03/12/2026). */
    @PostMapping("/virements")
    @ResponseStatus(HttpStatus.CREATED)
    public com.mbsc.finapp.service.VirementInterneService.VirementResponse virer(
            @Valid @RequestBody com.mbsc.finapp.service.VirementInterneService.VirementRequest req) {
        return virements.virer(req);
    }

    /**
     * Achat de marchandise regle en especes : genere le decaissement
     * (D 601 / C 571) ET l'entree en stock (D 311 / C 6031) — voir
     * {@code CaisseService.acheterMarchandise}.
     */
    @PostMapping("/achats")
    @ResponseStatus(HttpStatus.CREATED)
    public TransactionCaisseResponse acheterMarchandise(@Valid @RequestBody AchatMarchandiseRequest req) {
        return service.acheterMarchandise(req);
    }

    /**
     * Reglement en especes des camions de minerais receptionnes
     * (D 4011 Fournisseurs / C 571 Caisse) — voir
     * {@code CaisseService.reglerCamionsMinerai}.
     */
    @PostMapping("/reglements-minerais")
    @ResponseStatus(HttpStatus.CREATED)
    public TransactionCaisseResponse reglerCamionsMinerai(@Valid @RequestBody ReglementCamionsRequest req) {
        return service.reglerCamionsMinerai(req);
    }

    @GetMapping("/transactions")
    public List<TransactionCaisseResponse> listerTransactions() {
        return service.listerTransactions();
    }

    @PostMapping("/notes/{noteId}/payer")
    @ResponseStatus(HttpStatus.CREATED)
    public TransactionCaisseResponse payerNote(@PathVariable Long noteId) {
        return service.payerNote(noteId);
    }

    @PostMapping("/notes/{noteId}/encaisser")
    @ResponseStatus(HttpStatus.CREATED)
    public TransactionCaisseResponse encaisserNote(@PathVariable Long noteId) {
        return service.encaisserNote(noteId);
    }

    // ── Retours de fonds : notes payees reduites par leur emetteur, argent a recevoir en especes ──

    @GetMapping("/retours-fonds")
    public List<RetourFondsResponse> retoursFonds(@RequestParam(required = false) StatutRetourFonds statut) {
        return retourFonds.lister(statut);
    }

    @PostMapping("/retours-fonds/{id}/valider")
    public RetourFondsResponse validerRetourFonds(@PathVariable Long id) {
        return retourFonds.valider(id);
    }

    @PostMapping("/retours-fonds/{id}/refuser")
    public RetourFondsResponse refuserRetourFonds(@PathVariable Long id, @Valid @RequestBody RefusRetourFondsRequest req) {
        return retourFonds.refuser(id, req.motif());
    }

    @GetMapping("/grand-livre")
    public List<EcritureResponse> grandLivre() {
        return service.grandLivre();
    }

    // L'endpoint POST /caisse/ecritures (écriture directe à une seule jambe)
    // a été retiré : il violait la partie double. Utiliser les pièces
    // comptables (POST /comptabilite/pieces) ou les opérations de caisse.

    @GetMapping("/balance")
    public List<LigneBalanceResponse> balance() {
        return service.balance();
    }

    /** Soldes des comptes de trésorerie (classe 5), seuls lisibles par le caissier. */
    @GetMapping("/soldes-tresorerie")
    public List<LigneBalanceResponse> soldesTresorerie(
            @org.springframework.web.bind.annotation.RequestParam(required = false)
            @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE)
            java.time.LocalDate au) {
        return service.soldesTresorerie(au);
    }

    /** Journal de caisse ; {@code devise} : USD (devise de base, par defaut) ou CDF (converti au taux du dernier jour). */
    @GetMapping("/journal")
    public LivreJournalResponse journal(
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au,
        @RequestParam(required = false) Devise devise
    ) {
        return service.journal(du, au, devise);
    }

    /**
     * Rapport de caisse du jour, de la semaine ou du mois qui contient {@code date} (aujourd'hui par defaut), dans la
     * devise demandee (USD par defaut) : voir {@code RapportCaisseService}.
     */
    @GetMapping("/rapport")
    public RapportCaisseResponse rapport(
        @RequestParam PeriodeRapport periode,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
        @RequestParam(required = false) Devise devise
    ) {
        return rapportCaisse.rapport(periode, date, devise);
    }
}
