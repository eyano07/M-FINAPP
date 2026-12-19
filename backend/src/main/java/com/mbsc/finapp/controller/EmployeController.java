package com.mbsc.finapp.controller;

import com.mbsc.finapp.dto.drh.EmployeRequest;
import com.mbsc.finapp.dto.drh.EmployeResponse;
import com.mbsc.finapp.service.AvanceSalaireService;
import com.mbsc.finapp.service.DrhExcelService;
import com.mbsc.finapp.service.EmployeFicheService;
import com.mbsc.finapp.service.EmployePhotoService;
import com.mbsc.finapp.service.EmployeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Personnel (module DRH_PERSONNEL). Le préfixe /drh/employes est rattaché à
 * {@code ModuleMetier.DRH_PERSONNEL} par {@code ModuleAccessFilter}.
 */
@RestController
@RequestMapping("/drh/employes")
@RequiredArgsConstructor
public class EmployeController {

    private final EmployeService service;
    private final DrhExcelService excelService;
    private final AvanceSalaireService avanceService;
    private final EmployePhotoService photoService;
    private final EmployeFicheService ficheService;
    private final com.mbsc.finapp.service.LienUtilisateurAgentService lienUtilisateur;

    /** Comptes utilisateurs proposés au rattachement d'un agent, avec l'agent déjà rattaché. */
    @GetMapping("/utilisateurs")
    public List<com.mbsc.finapp.service.LienUtilisateurAgentService.UtilisateurLiable> utilisateursLiables() {
        return lienUtilisateur.utilisateurs();
    }

    /** Fiche détaillée : bulletins de l'agent et nombre de fois où il a été payé. */
    @GetMapping("/{id}/paiements")
    public EmployeFicheService.HistoriquePaie paiements(@PathVariable Long id) {
        return ficheService.historique(id);
    }

    /** Photo d'identité (type passeport) de l'agent, facultative : ajout ou remplacement. */
    @PostMapping(value = "/{id}/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public EmployeResponse remplacerPhoto(@PathVariable Long id, @RequestParam("fichier") org.springframework.web.multipart.MultipartFile fichier) {
        return photoService.remplacer(id, fichier);
    }

    @DeleteMapping("/{id}/photo")
    public EmployeResponse retirerPhoto(@PathVariable Long id) {
        return photoService.retirer(id);
    }

    @GetMapping("/{id}/photo")
    public ResponseEntity<org.springframework.core.io.Resource> photo(@PathVariable Long id) {
        var t = photoService.telecharger(id);
        MediaType type = t.typeMime() != null ? MediaType.parseMediaType(t.typeMime()) : MediaType.APPLICATION_OCTET_STREAM;
        return ResponseEntity.ok().contentType(type)
            .header(HttpHeaders.CACHE_CONTROL, "private, max-age=300")
            .body(t.ressource());
    }

    @GetMapping
    public List<EmployeResponse> lister(@RequestParam(required = false) String q) {
        return service.rechercher(q);
    }

    @GetMapping("/{id}")
    public EmployeResponse consulter(@PathVariable Long id) {
        return service.consulter(id);
    }

    /**
     * Avance ouverte de l'agent (audit DRH du 15/11/2026, D-06) : solde débiteur de son compte d'avances, moins les
     * avances déjà retenues sur ses bulletins non comptabilisés. Préremplit l'avance du formulaire de bulletin.
     */
    @GetMapping("/{id}/avance-ouverte")
    public AvanceSalaireService.AvanceOuverte avanceOuverte(@PathVariable Long id) {
        return avanceService.consulter(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EmployeResponse creer(@Valid @RequestBody EmployeRequest req) {
        return service.creer(req);
    }

    @PutMapping("/{id}")
    public EmployeResponse modifier(@PathVariable Long id, @Valid @RequestBody EmployeRequest req) {
        return service.modifier(id, req);
    }

    @PatchMapping("/{id}/desactiver")
    public EmployeResponse desactiver(@PathVariable Long id) {
        return service.desactiver(id);
    }

    @PatchMapping("/{id}/reactiver")
    public EmployeResponse reactiver(@PathVariable Long id) {
        return service.reactiver(id);
    }

    /** Registre des employés en classeur Excel (voir {@code DrhExcelService}). */
    @GetMapping("/export")
    public ResponseEntity<byte[]> exporter() {
        byte[] classeur = excelService.genererClasseurEmployes();
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"Employes_MBSC.xlsx\"")
            .body(classeur);
    }
}
