package com.mbsc.finapp.controller;

import com.mbsc.finapp.dto.admin.CompteDetailResponse;
import com.mbsc.finapp.dto.admin.CompteRequest;
import com.mbsc.finapp.dto.admin.CompteResponse;
import com.mbsc.finapp.dto.admin.CompteUpdateRequest;
import com.mbsc.finapp.dto.admin.ImportJournalResponse;
import com.mbsc.finapp.dto.admin.TauxChangeRequest;
import com.mbsc.finapp.dto.admin.TauxChangeResponse;
import com.mbsc.finapp.dto.admin.AssujettissementTvaRequest;
import com.mbsc.finapp.dto.admin.TauxTvaRequest;
import com.mbsc.finapp.dto.admin.TauxTvaResponse;
import com.mbsc.finapp.dto.admin.UserCreateRequest;
import com.mbsc.finapp.dto.admin.UserResponse;
import com.mbsc.finapp.dto.admin.UserUpdateRequest;
import com.mbsc.finapp.dto.parametrage.InformationsLiasse;
import com.mbsc.finapp.dto.parametrage.ModuleActifRequest;
import com.mbsc.finapp.dto.parametrage.ModuleConfigResponse;
import com.mbsc.finapp.dto.parametrage.ModuleImpactResponse;
import com.mbsc.finapp.dto.parametrage.NiveauPermissionRequest;
import com.mbsc.finapp.dto.parametrage.ParametresEntrepriseRequest;
import com.mbsc.finapp.dto.parametrage.ParametresEntrepriseResponse;
import com.mbsc.finapp.dto.parametrage.RoleLibelleRequest;
import com.mbsc.finapp.dto.parametrage.RolePermissionResponse;
import com.mbsc.finapp.domain.enums.ModuleMetier;
import com.mbsc.finapp.domain.enums.RoleType;
import com.mbsc.finapp.service.AdminService;
import com.mbsc.finapp.service.instance.ActionsDistantesService;
import com.mbsc.finapp.service.instance.InstanceService;
import com.mbsc.finapp.service.ModuleConfigService;
import com.mbsc.finapp.service.ParametresEntrepriseService;
import com.mbsc.finapp.service.ImportJournalService;
import com.mbsc.finapp.service.PermissionService;
import com.mbsc.finapp.service.RoleLibelleService;
import com.mbsc.finapp.service.TauxTvaService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * Endpoints de lecture pour l'administration et les referentiels partages.
 * Le controle d'acces fin est porte par {@link AdminService} (et les
 * services de parametrage pour les nouveaux endpoints ci-dessous).
 */
@RestController
@RequiredArgsConstructor
public class AdminController {

    private final AdminService service;
    private final com.mbsc.finapp.service.LienUtilisateurAgentService lienAgent;
    /** Copie en ligne d'un serveur local (V133) : l'activation d'un compte y est immediate puis relayee. */
    private final InstanceService instance;
    private final ActionsDistantesService relais;
    private final TauxTvaService tauxTvaService;
    private final com.mbsc.finapp.service.CotisationsEtatService cotisationsEtatService;
    private final ParametresEntrepriseService parametresService;
    private final ModuleConfigService moduleConfigService;
    private final PermissionService permissionService;
    private final RoleLibelleService roleLibelleService;
    private final ImportJournalService importJournalService;

    /** Plan comptable OHADA (referentiel partage). */
    @GetMapping("/comptes")
    public List<CompteResponse> comptes() {
        return service.listerComptes();
    }

    /** Detail d'un compte, rubriques du referentiel SYSCOHADA commente incluses. */
    @GetMapping("/comptes/{id}")
    public CompteDetailResponse compte(@PathVariable Long id) {
        return service.consulterCompte(id);
    }

    /** Ajoute un compte manuellement (ADMIN). */
    @PostMapping("/comptes")
    @ResponseStatus(HttpStatus.CREATED)
    public CompteResponse ajouterCompte(@Valid @RequestBody CompteRequest req) {
        return service.ajouterCompte(req);
    }

    /** Renomme un compte manuel (ADMIN, DFIN). */
    @PutMapping("/comptes/{id}")
    public CompteResponse modifierCompte(@PathVariable Long id, @Valid @RequestBody CompteUpdateRequest req) {
        return service.modifierCompte(id, req);
    }

    /** Supprime un compte manuel (ADMIN). */
    @DeleteMapping("/comptes/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimerCompte(@PathVariable Long id) {
        service.supprimerCompte(id);
    }

    /** Active/désactive un compte (ADMIN) : alternative à la suppression. */
    @PatchMapping("/comptes/{id}/toggle-actif")
    public CompteResponse toggleCompteActif(@PathVariable Long id) {
        return service.toggleCompteActif(id);
    }

    /** Annuaire des utilisateurs (ADMIN). */
    @GetMapping("/admin/users")
    public List<UserResponse> utilisateurs() {
        return service.listerUtilisateurs();
    }

    /** Agents (fiches employé) proposés au rattachement d'un utilisateur, avec le compte déjà rattaché (ADMIN). */
    @GetMapping("/admin/users/agents")
    public List<com.mbsc.finapp.service.LienUtilisateurAgentService.AgentLiable> agentsLiables() {
        return lienAgent.agents();
    }

    /** Crée un nouvel utilisateur (ADMIN). */
    @PostMapping("/admin/users")
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse creerUtilisateur(@Valid @RequestBody UserCreateRequest req) {
        return service.creerUtilisateur(req);
    }

    /** Modifie un utilisateur (ADMIN). */
    @PutMapping("/admin/users/{id}")
    public UserResponse modifierUtilisateur(@PathVariable Long id, @Valid @RequestBody UserUpdateRequest req) {
        return service.modifierUtilisateur(id, req);
    }

    /** Active ou désactive un utilisateur (ADMIN). */
    @PatchMapping("/admin/users/{id}/actif")
    public UserResponse toggleActif(@PathVariable Long id) {
        // Copie en ligne : effet immediat ici (connexion bloquee), puis applique par le serveur local.
        return instance.estMiroir() ? relais.enregistrerActivation(id) : service.toggleActif(id);
    }

    /** Taux de change actuel + historique (tout utilisateur authentifie). */
    @GetMapping("/admin/taux-change")
    public TauxChangeResponse getTauxChange() {
        return service.getTauxChange();
    }

    /** Enregistre un nouveau taux de change (ADMIN). */
    @PostMapping("/admin/taux-change")
    @ResponseStatus(HttpStatus.CREATED)
    public TauxChangeResponse.HistoriqueEntry enregistrerTaux(@Valid @RequestBody TauxChangeRequest req) {
        return service.enregistrerTaux(req);
    }

    /** Taux de TVA en vigueur + historique (tout utilisateur authentifie). */
    @GetMapping("/admin/taux-tva")
    public TauxTvaResponse getTauxTva() {
        return tauxTvaService.consulter();
    }

    /** Enregistre un nouveau taux de TVA (ADMIN). */
    @PostMapping("/admin/taux-tva")
    @ResponseStatus(HttpStatus.CREATED)
    public TauxTvaResponse.HistoriqueEntry enregistrerTauxTva(@Valid @RequestBody TauxTvaRequest req) {
        return tauxTvaService.enregistrer(req);
    }

    /** Régime de TVA de l'entreprise : assujettie ou non (ADMIN). */
    @PutMapping("/admin/taux-tva/assujettissement")
    public TauxTvaResponse definirAssujettissementTva(@Valid @RequestBody AssujettissementTvaRequest req) {
        return tauxTvaService.definirAssujettissement(req.assujetti());
    }

    /** Panneaux IPR, INSS et INPP du tableau de bord : affichés ou masqués (ADMIN). */
    @GetMapping("/admin/panneaux-cotisations")
    public com.mbsc.finapp.service.CotisationsEtatService.VisibiliteResponse panneauxCotisations() {
        return cotisationsEtatService.visibilite();
    }

    /** Mode « Fiscalité fixe » : montants mensuels IPR, INSS et INPP fixés par l'administrateur (ADMIN). */
    @GetMapping("/admin/fiscalite-fixe")
    public com.mbsc.finapp.service.CotisationsEtatService.FiscaliteFixe fiscaliteFixe() {
        return cotisationsEtatService.fiscaliteFixe();
    }

    @PutMapping("/admin/fiscalite-fixe")
    public com.mbsc.finapp.service.CotisationsEtatService.FiscaliteFixe definirFiscaliteFixe(
            @RequestBody com.mbsc.finapp.service.CotisationsEtatService.FiscaliteFixe f) {
        return cotisationsEtatService.definirFiscaliteFixe(f);
    }

    @PutMapping("/admin/panneaux-cotisations")
    public com.mbsc.finapp.service.CotisationsEtatService.VisibiliteResponse definirPanneauxCotisations(
            @RequestBody com.mbsc.finapp.service.CotisationsEtatService.Visibilite v) {
        return cotisationsEtatService.definirVisibilite(v);
    }

    // ---------------------------------------------------------------------
    // Identite de l'entreprise (nom, slogan, logo)
    // ---------------------------------------------------------------------

    /** Parametres d'identite (tout utilisateur authentifie : affiches dans l'entete/le menu). */
    @GetMapping("/parametres")
    public ParametresEntrepriseResponse parametres() {
        return parametresService.obtenir();
    }

    /** Modifie nom / nom complet / slogan (ADMIN). */
    @PutMapping("/parametres")
    public ParametresEntrepriseResponse modifierParametres(@Valid @RequestBody ParametresEntrepriseRequest req) {
        return parametresService.mettreAJour(req);
    }

    /** Préfixe des matricules des agents, à définir avant la création des agents (ADMIN). */
    @PutMapping("/parametres/prefixe-matricule")
    public ParametresEntrepriseResponse definirPrefixeMatricule(@RequestBody java.util.Map<String, String> corps) {
        return parametresService.definirPrefixeMatricule(corps.get("prefixe"));
    }

    /** Renseignements de la liasse OHADA : page de garde, fiches R1 à R3 (ADMIN). */
    @GetMapping("/parametres/liasse")
    public InformationsLiasse liasse() {
        return parametresService.obtenirLiasse();
    }

    /** Enregistre les renseignements de la liasse OHADA, tous facultatifs (ADMIN). */
    @PutMapping("/parametres/liasse")
    public InformationsLiasse modifierLiasse(@Valid @RequestBody InformationsLiasse infos) {
        return parametresService.mettreAJourLiasse(infos);
    }

    /** Remplace le logo (ADMIN). */
    @PostMapping(value = "/parametres/logo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ParametresEntrepriseResponse remplacerLogo(@RequestParam("fichier") MultipartFile fichier) {
        return parametresService.mettreAJourLogo(fichier);
    }

    /**
     * Sert le logo actuel. Volontairement PUBLIC (voir {@code SecurityConfig})
     * pour rester visible sur la page de connexion, avant authentification.
     */
    @GetMapping("/parametres/logo")
    public ResponseEntity<Resource> logo() {
        var telechargement = parametresService.telechargerLogo();
        MediaType type = telechargement.typeMime() != null
            ? MediaType.parseMediaType(telechargement.typeMime())
            : MediaType.APPLICATION_OCTET_STREAM;
        // Le logo est public et servi sur le domaine de l'application : même si un
        // ancien logo SVG était resté en base, ces en-têtes empêchent tout script
        // qu'il contiendrait de s'exécuter (audit sécurité du 05/10/2026, S-08).
        return ResponseEntity.ok()
            .contentType(type)
            .header(HttpHeaders.CACHE_CONTROL, "public, max-age=31536000, immutable")
            .header("X-Content-Type-Options", "nosniff")
            .header("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; sandbox")
            .body(telechargement.ressource());
    }

    // ---------------------------------------------------------------------
    // Modules metier activables/desactivables
    // ---------------------------------------------------------------------

    /** Etat actif/inactif de chaque module (tout utilisateur authentifie : necessaire a la navigation). */
    @GetMapping("/admin/modules")
    public List<ModuleConfigResponse> modules() {
        return moduleConfigService.lister();
    }

    /** Active ou desactive un module (ADMIN). */
    @PutMapping("/admin/modules/{module}")
    public ModuleConfigResponse definirModule(@PathVariable ModuleMetier module, @Valid @RequestBody ModuleActifRequest req) {
        return moduleConfigService.definir(module, req.actif());
    }

    /**
     * Apercu d'une bascule de module (ADMIN) : roles qui disparaitraient et comptes qui seraient desactives.
     * Lecture seule — l'ecran l'affiche avant de demander confirmation.
     */
    @GetMapping("/admin/modules/{module}/impact")
    public ModuleImpactResponse impactModule(@PathVariable ModuleMetier module, @RequestParam(defaultValue = "false") boolean actif) {
        return moduleConfigService.impact(module, actif);
    }

    // ---------------------------------------------------------------------
    // Grille de permissions role x module (ADMIN)
    // ---------------------------------------------------------------------

    /** Grille complete role x module (ADMIN uniquement : c'est la configuration de securite elle-meme). */
    @GetMapping("/admin/permissions")
    public List<RolePermissionResponse> permissions() {
        return permissionService.listerGrille();
    }

    /** Definit le niveau d'un role sur un module (ADMIN). */
    @PutMapping("/admin/permissions/{role}/{module}")
    public RolePermissionResponse definirPermission(
            @PathVariable RoleType role, @PathVariable ModuleMetier module,
            @Valid @RequestBody NiveauPermissionRequest req) {
        return permissionService.definir(role, module, req.niveau());
    }

    /** Libelles d'affichage des roles (tout utilisateur authentifie : en-tete, listes, menus). */
    @GetMapping("/roles/libelles")
    public Map<RoleType, String> libellesRoles() {
        return roleLibelleService.lister();
    }

    /**
     * Roles qu'on peut attribuer aujourd'hui (ADMIN) : ceux dont le module n'est pas desactive. Un role lie a un
     * module desactive disparait de la gestion des utilisateurs jusqu'a la reactivation du module.
     */
    @GetMapping("/admin/roles/disponibles")
    public List<RoleType> rolesDisponibles() {
        return service.rolesDisponibles();
    }

    /** Renomme l'affichage d'un role, sans toucher a ses droits (ADMIN). Libelle vide = defaut. */
    @PutMapping("/admin/roles/{role}/libelle")
    public Map<RoleType, String> definirLibelleRole(
            @PathVariable RoleType role, @Valid @RequestBody RoleLibelleRequest req) {
        return roleLibelleService.definir(role, req.libelle());
    }

    /** Permissions effectives de l'utilisateur courant, par module (navigation, garde de page cote frontend). */
    @GetMapping("/mes-permissions")
    public java.util.Map<ModuleMetier, com.mbsc.finapp.domain.enums.NiveauPermission> mesPermissions() {
        return permissionService.mesPermissions();
    }

    // ── Import de journal ────────────────────────────────────────────────

    /**
     * Importe un journal comptable (.xlsx ou .csv) pour peupler l'application.
     *
     * <p>Le bilan, la balance et le compte de resultat etant tous recalcules a
     * partir du grand livre, importer le journal alimente l'ensemble des etats
     * d'un seul geste.</p>
     *
     * @param simulation true (defaut) pour analyser le fichier sans rien ecrire
     */
    @PostMapping(value = "/admin/import/journal", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImportJournalResponse importerJournal(
        @RequestParam("fichier") MultipartFile fichier,
        @RequestParam(name = "simulation", defaultValue = "true") boolean simulation,
        @RequestParam(name = "substitutions", required = false) String substitutions,
        @RequestParam(name = "regroupement", defaultValue = "REFERENCE")
            ImportJournalService.ModeRegroupement regroupement,
        @RequestParam(name = "devise", defaultValue = "CDF")
            com.mbsc.finapp.domain.enums.Devise devise,
        // Sans choix explicite, on AJOUTE : effacer des ecritures doit toujours etre demande. Le defaut etait
        // REMPLACER alors que l'ecran n'envoyait pas ce parametre : choisir « Ajouter » effacait quand meme tout.
        @RequestParam(name = "modeImport", defaultValue = "AJOUTER")
            ImportJournalService.ModeImport modeImport
    ) {
        return importJournalService.importer(fichier, simulation,
            parserSubstitutions(substitutions), regroupement, devise, modeImport);
    }

    /**
     * Substitutions de comptes validees par l'administrateur, transmises en
     * "ancien:nouveau,ancien:nouveau". Format volontairement simple : la
     * requete etant multipart, y glisser du JSON imposerait une partie
     * supplementaire sans rien apporter.
     */
    private java.util.Map<String, String> parserSubstitutions(String brut) {
        java.util.Map<String, String> resultat = new java.util.LinkedHashMap<>();
        if (brut == null || brut.isBlank()) {
            return resultat;
        }
        for (String paire : brut.split(",")) {
            String[] p = paire.split(":", 2);
            if (p.length == 2 && !p[0].isBlank() && !p[1].isBlank()) {
                resultat.put(p[0].trim(), p[1].trim());
            }
        }
        return resultat;
    }

    /**
     * Prepare le plan comptable pour ce fichier : cree les comptes absents et
     * retient les sous-comptes de saisie. Renvoie les substitutions a appliquer.
     */
    @PostMapping(value = "/admin/import/journal/correction-auto", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, String> corrigerAutomatiquement(
        @RequestParam("fichier") MultipartFile fichier,
        @RequestParam(name = "regroupement", defaultValue = "REFERENCE")
            ImportJournalService.ModeRegroupement regroupement
    ) {
        return importJournalService.corrigerAutomatiquement(fichier, regroupement);
    }

    /**
     * Renvoie le fichier journal corrige des substitutions retenues, pret a
     * etre reimporte et a archiver.
     */
    @PostMapping(value = "/admin/import/journal/correction", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> fichierJournalCorrige(
        @RequestParam("fichier") MultipartFile fichier,
        @RequestParam(name = "substitutions", required = false) String substitutions
    ) {
        byte[] corrige = importJournalService.genererFichierCorrige(fichier, parserSubstitutions(substitutions));
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
            .header(HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename=\"Journal_corrige.xlsx\"")
            .body(corrige);
    }

    /** Modele de fichier d'import, aux colonnes attendues. */
    @GetMapping("/admin/import/journal/modele")
    public ResponseEntity<byte[]> modeleImportJournal() {
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
            .header(HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename=\"Modele_import_journal.xlsx\"")
            .body(importJournalService.modele());
    }
}
