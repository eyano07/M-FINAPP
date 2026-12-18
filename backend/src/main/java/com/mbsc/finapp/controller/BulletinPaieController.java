package com.mbsc.finapp.controller;

import com.mbsc.finapp.domain.enums.OrganismePaie;
import com.mbsc.finapp.dto.drh.BulletinPaieRequest;
import com.mbsc.finapp.dto.drh.NotesPaieResponse;
import com.mbsc.finapp.dto.notes.ActionWorkflowRequest;
import com.mbsc.finapp.service.PaieNoteService;
import com.mbsc.finapp.dto.drh.BulletinPaieResponse;
import com.mbsc.finapp.dto.drh.DeclarationSocialeResponse;
import com.mbsc.finapp.dto.drh.ResultatCalculPaie;
import com.mbsc.finapp.service.BulletinPaieService;
import com.mbsc.finapp.service.DeclarationSocialeService;
import com.mbsc.finapp.service.DrhExcelService;
import com.mbsc.finapp.service.DemandeCloturePaieService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Bulletins de paie (module DRH_PAIE). Le préfixe /drh/bulletins est
 * rattaché à {@code ModuleMetier.DRH_PAIE} par {@code ModuleAccessFilter}.
 */
@RestController
@RequestMapping("/drh/bulletins")
@RequiredArgsConstructor
public class BulletinPaieController {

    private final BulletinPaieService service;
    private final DrhExcelService excelService;
    private final DeclarationSocialeService declarationService;
    private final PaieNoteService paieNoteService;
    private final com.mbsc.finapp.service.CotisationsEtatService cotisationsEtatService;
    private final DemandeCloturePaieService demandesCloture;

    @GetMapping
    public List<BulletinPaieResponse> lister(@RequestParam Integer mois, @RequestParam Integer annee) {
        return service.listerParPeriode(mois, annee);
    }

    /** Bordereau recapitulatif CNSS / ONEM / INPP / IPR de la periode. */
    @GetMapping("/declaration-sociale")
    public DeclarationSocialeResponse declarationSociale(
        @RequestParam Integer mois, @RequestParam Integer annee) {
        return declarationService.etablir(mois, annee);
    }

    @GetMapping("/{id}")
    public BulletinPaieResponse consulter(@PathVariable Long id) {
        return service.consulter(id);
    }

    @PostMapping("/simuler")
    public ResultatCalculPaie simuler(@Valid @RequestBody BulletinPaieRequest req) {
        return service.simuler(req);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BulletinPaieResponse creer(@Valid @RequestBody BulletinPaieRequest req) {
        return service.creer(req);
    }

    @PutMapping("/{id}")
    public BulletinPaieResponse modifier(@PathVariable Long id, @Valid @RequestBody BulletinPaieRequest req) {
        return service.modifier(id, req);
    }

    @PostMapping("/{id}/valider")
    public BulletinPaieResponse valider(@PathVariable Long id) {
        return service.valider(id);
    }

    @PostMapping("/{id}/devalider")
    public BulletinPaieResponse devalider(@PathVariable Long id) {
        return service.devalider(id);
    }

    @PostMapping("/{id}/annuler")
    public BulletinPaieResponse annuler(@PathVariable Long id) {
        return service.annuler(id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimer(@PathVariable Long id) {
        service.supprimer(id);
    }

    // ── Demande de clôture (18/12/2026) : le DRH demande, le DFIN clôture ou rejette ──

    @GetMapping("/demande-cloture")
    public DemandeCloturePaieService.Demande demandeCloture(@RequestParam Integer mois, @RequestParam Integer annee) {
        return demandesCloture.etat(mois, annee);
    }

    @PostMapping("/demande-cloture")
    public DemandeCloturePaieService.Demande demanderCloture(@RequestParam Integer mois, @RequestParam Integer annee) {
        return demandesCloture.demander(mois, annee);
    }

    @PostMapping("/demande-cloture/rejeter")
    public DemandeCloturePaieService.Demande rejeterCloture(@RequestParam Integer mois, @RequestParam Integer annee,
                                                           @Valid @RequestBody DemandeCloturePaieService.RejetRequest r) {
        return demandesCloture.rejeter(mois, annee, r.motif());
    }

    @PostMapping("/cloturer")
    public List<BulletinPaieResponse> cloturerPeriode(@RequestParam Integer mois, @RequestParam Integer annee) {
        return service.cloturerPeriode(mois, annee);
    }

    /** Mode de comptabilisation manuel : écrit la constatation de la paie d'un mois clôturé (DFIN). */
    @PostMapping("/comptabiliser")
    public List<BulletinPaieResponse> comptabiliserPeriode(@RequestParam Integer mois, @RequestParam Integer annee) {
        return service.comptabiliserPeriode(mois, annee);
    }

    @PostMapping("/rouvrir")
    public List<BulletinPaieResponse> rouvrirPeriode(@RequestParam Integer mois, @RequestParam Integer annee) {
        return service.rouvrirPeriode(mois, annee);
    }

    // ── Règlement de la paie : note de paie et notes fiscales (voir PaieNoteService) ──

    @GetMapping("/reglement")
    public NotesPaieResponse reglement(@RequestParam Integer mois, @RequestParam Integer annee) {
        return paieNoteService.etat(mois, annee);
    }

    @PostMapping("/reglement/note-paie")
    public NotesPaieResponse creerNotePaie(@RequestParam Integer mois, @RequestParam Integer annee) {
        return paieNoteService.creerNotePaie(mois, annee);
    }

    @PostMapping("/reglement/notes-impots/{organisme}")
    public NotesPaieResponse creerNoteImpot(@PathVariable OrganismePaie organisme,
                                            @RequestParam Integer mois, @RequestParam Integer annee) {
        cotisationsEtatService.exigerModeCalcule(organisme);
        return paieNoteService.creerNoteImpot(mois, annee, organisme);
    }

    @PostMapping("/reglement/notes/{noteId}/annuler")
    public NotesPaieResponse annulerNote(@PathVariable Long noteId,
                                         @Valid @RequestBody(required = false) ActionWorkflowRequest action) {
        return paieNoteService.annulerNote(noteId, action == null ? null : action.commentaire());
    }

    /** Registre de paie "DEBOURS MBSC" de la période, en classeur Excel (voir {@code DrhExcelService}). */
    @GetMapping("/export")
    public ResponseEntity<byte[]> exporter(@RequestParam Integer mois, @RequestParam Integer annee) {
        byte[] classeur = excelService.genererDeboursMbsc(mois, annee);
        String nomFichier = String.format("DEBOURS_MBSC_%02d-%d.xlsx", mois, annee);
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + nomFichier + "\"")
            .body(classeur);
    }
}
