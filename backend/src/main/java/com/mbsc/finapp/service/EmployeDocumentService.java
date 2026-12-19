package com.mbsc.finapp.service;

import com.mbsc.finapp.exception.RessourceIntrouvableException;
import com.mbsc.finapp.repository.EmployeRepository;
import com.mbsc.finapp.security.CurrentUserProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.sql.PreparedStatement;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Documents facultatifs attachés à un agent (19/12/2026) : contrat, CV, aptitude physique, bonne vie et mœurs, carte
 * d'identité, carte ONEM… en PDF ou en image, 3 Mo au plus (l'écran compresse une image plus lourde avant l'envoi).
 * Le fichier est renommé « <type de document> - <nom de l'agent> » (pour « Autre document », la précision remplace le
 * type). Consultables et téléchargeables depuis la fiche de l'agent.
 */
@Service
@RequiredArgsConstructor
public class EmployeDocumentService {

    /** Types proposés à l'écran ; AUTRE se précise par le libellé. */
    public static final Map<String, String> TYPES = new java.util.LinkedHashMap<>();
    static {
        TYPES.put("CONTRAT", "Contrat de travail");
        TYPES.put("CV", "Curriculum vitae");
        TYPES.put("APTITUDE_PHYSIQUE", "Certificat d'aptitude physique");
        TYPES.put("BONNE_VIE_MOEURS", "Certificat de bonne vie et mœurs");
        TYPES.put("CARTE_IDENTITE", "Copie de la carte d'identité");
        TYPES.put("CARTE_ONEM", "Carte ONEM");
        TYPES.put("DIPLOME", "Diplôme");
        TYPES.put("AUTRE", "Autre document");
    }
    static final Set<String> MIME_AUTORISES = Set.of("application/pdf", "image/jpeg", "image/jpg", "image/png", "image/webp");
    static final long TAILLE_MAX_OCTETS = 3L * 1024 * 1024;

    private final JdbcTemplate jdbc;
    private final EmployeRepository employes;
    private final StorageService storage;
    private final CurrentUserProvider currentUser;

    public record DocumentEmploye(Long id, String type, String typeLibelle, String libelle, String nomFichier,
                                  String typeMime, long taille, LocalDateTime dateAjout, String ajoutePar) {}

    public record Telechargement(Resource ressource, String typeMime, String nomFichier) {}

    @PreAuthorize("hasAnyRole('RESP_DRH', 'ADMIN')")
    @Transactional(readOnly = true)
    public List<DocumentEmploye> lister(Long employeId) {
        exigerEmploye(employeId);
        return jdbc.query("""
                select id, type_document, libelle, nom_fichier, type_mime, taille, date_ajout, ajoute_par
                from drh_documents_employe where employe_id = ? order by date_ajout desc, id desc""",
            (rs, i) -> new DocumentEmploye(rs.getLong("id"), rs.getString("type_document"),
                TYPES.getOrDefault(rs.getString("type_document"), rs.getString("type_document")),
                rs.getString("libelle"), rs.getString("nom_fichier"), rs.getString("type_mime"), rs.getLong("taille"),
                rs.getTimestamp("date_ajout").toLocalDateTime(), rs.getString("ajoute_par")),
            employeId);
    }

    @PreAuthorize("hasAnyRole('RESP_DRH', 'ADMIN')")
    @Transactional
    public DocumentEmploye ajouter(Long employeId, String type, String libelle, MultipartFile fichier) {
        var employe = employes.findById(employeId)
            .orElseThrow(() -> RessourceIntrouvableException.of("Employe", employeId));
        if (type == null || !TYPES.containsKey(type)) {
            throw new IllegalArgumentException("Type de document inconnu.");
        }
        if (fichier == null || fichier.isEmpty()) {
            throw new IllegalArgumentException("Le fichier est vide ou absent.");
        }
        if (fichier.getSize() > TAILLE_MAX_OCTETS) {
            throw new IllegalArgumentException("Le document dépasse la taille maximale autorisée (3 Mo).");
        }
        String mime = fichier.getContentType() == null ? "" : fichier.getContentType().toLowerCase();
        if (!MIME_AUTORISES.contains(mime)) {
            throw new IllegalArgumentException("Format non autorisé. Formats acceptés : PDF, JPEG, PNG, WEBP.");
        }
        String lib = StringUtils.hasText(libelle) ? libelle.trim() : null;
        if (lib != null && lib.length() > 200) {
            throw new IllegalArgumentException("Le libellé ne doit pas dépasser 200 caractères.");
        }
        String nom = nomDocument(type, lib, employe.getNomComplet(), mime);
        String chemin = storage.enregistrer("employes/documents", fichier);
        String auteur = currentUser.requireUser().getEmail();
        GeneratedKeyHolder cle = new GeneratedKeyHolder();
        final String nomFichier = nom;
        jdbc.update(c -> {
            PreparedStatement ps = c.prepareStatement("""
                insert into drh_documents_employe(employe_id, type_document, libelle, nom_fichier, chemin_stockage,
                    type_mime, taille, ajoute_par) values (?, ?, ?, ?, ?, ?, ?, ?)""", new String[]{"id"});
            ps.setLong(1, employeId);
            ps.setString(2, type);
            ps.setString(3, lib);
            ps.setString(4, nomFichier);
            ps.setString(5, chemin);
            ps.setString(6, mime);
            ps.setLong(7, fichier.getSize());
            ps.setString(8, auteur);
            return ps;
        }, cle);
        Long id = cle.getKey().longValue();
        return lister(employeId).stream().filter(d -> d.id().equals(id)).findFirst().orElseThrow();
    }

    @PreAuthorize("hasAnyRole('RESP_DRH', 'ADMIN')")
    @Transactional(readOnly = true)
    public Telechargement telecharger(Long employeId, Long documentId) {
        Map<String, Object> d = charger(employeId, documentId);
        return new Telechargement(storage.charger((String) d.get("chemin_stockage")), (String) d.get("type_mime"),
            (String) d.get("nom_fichier"));
    }

    @PreAuthorize("hasAnyRole('RESP_DRH', 'ADMIN')")
    @Transactional
    public void supprimer(Long employeId, Long documentId) {
        Map<String, Object> d = charger(employeId, documentId);
        jdbc.update("delete from drh_documents_employe where id = ?", documentId);
        storage.supprimer((String) d.get("chemin_stockage"));
    }

    /** « Contrat de travail - Claude Mande.pdf » ; pour AUTRE, la précision (si saisie) remplace le type. */
    static String nomDocument(String type, String libelle, String nomAgent, String mime) {
        String intitule = "AUTRE".equals(type) && StringUtils.hasText(libelle)
            ? Character.toUpperCase(libelle.trim().charAt(0)) + libelle.trim().substring(1)
            : TYPES.getOrDefault(type, "Document");
        String base = (intitule + " - " + (nomAgent == null ? "" : nomAgent.trim()))
            .replaceAll("[\\\\/:*?\"<>|]+", " ").replaceAll("\\s+", " ").trim();
        if (base.length() > 200) base = base.substring(0, 200).trim();
        String ext = switch (mime) {
            case "application/pdf" -> ".pdf";
            case "image/png" -> ".png";
            case "image/webp" -> ".webp";
            default -> ".jpg";
        };
        return base + ext;
    }

    private Map<String, Object> charger(Long employeId, Long documentId) {
        List<Map<String, Object>> l = jdbc.queryForList(
            "select chemin_stockage, type_mime, nom_fichier from drh_documents_employe where id = ? and employe_id = ?",
            documentId, employeId);
        if (l.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Document introuvable.");
        }
        return l.get(0);
    }

    private void exigerEmploye(Long employeId) {
        if (!employes.existsById(employeId)) {
            throw RessourceIntrouvableException.of("Employe", employeId);
        }
    }
}
