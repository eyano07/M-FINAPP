package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.Employe;
import com.mbsc.finapp.dto.drh.EmployeResponse;
import com.mbsc.finapp.exception.RessourceIntrouvableException;
import com.mbsc.finapp.repository.EmployeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.Set;

/**
 * Photo d'identité (type passeport) de la fiche employé, facultative (19/12/2026). Mêmes règles que la photo de profil
 * d'un utilisateur : JPEG, PNG ou WEBP, 5 Mo au plus, l'ancienne photo est supprimée du stockage quand elle est
 * remplacée ou retirée.
 */
@Service
@RequiredArgsConstructor
public class EmployePhotoService {

    static final Set<String> MIME_AUTORISES = Set.of("image/jpeg", "image/jpg", "image/png", "image/webp");
    static final long TAILLE_MAX_OCTETS = 5L * 1024 * 1024;

    private final EmployeRepository repository;
    private final StorageService storage;

    @PreAuthorize("hasAnyRole('RESP_DRH', 'ADMIN')")
    @Transactional
    public EmployeResponse remplacer(Long id, MultipartFile fichier) {
        if (fichier == null || fichier.isEmpty()) {
            throw new IllegalArgumentException("Le fichier est vide ou absent.");
        }
        if (fichier.getSize() > TAILLE_MAX_OCTETS) {
            throw new IllegalArgumentException("La photo dépasse la taille maximale autorisée (5 Mo).");
        }
        String type = fichier.getContentType();
        if (type == null || !MIME_AUTORISES.contains(type.toLowerCase())) {
            throw new IllegalArgumentException("Format non autorisé. Formats acceptés : JPEG, PNG, WEBP.");
        }
        Employe e = charger(id);
        String ancien = e.getPhotoCheminStockage();
        e.setPhotoCheminStockage(storage.enregistrer("employes", fichier));
        e.setPhotoTypeMime(type.toLowerCase());
        EmployeResponse rep = EmployeResponse.from(repository.save(e));
        if (ancien != null) {
            storage.supprimer(ancien);
        }
        return rep;
    }

    @PreAuthorize("hasAnyRole('RESP_DRH', 'ADMIN')")
    @Transactional
    public EmployeResponse retirer(Long id) {
        Employe e = charger(id);
        String ancien = e.getPhotoCheminStockage();
        e.setPhotoCheminStockage(null);
        e.setPhotoTypeMime(null);
        EmployeResponse rep = EmployeResponse.from(repository.save(e));
        if (ancien != null) {
            storage.supprimer(ancien);
        }
        return rep;
    }

    @PreAuthorize("hasAnyRole('RESP_DRH', 'ADMIN')")
    @Transactional(readOnly = true)
    public ProfilService.PhotoTelechargement telecharger(Long id) {
        Employe e = charger(id);
        if (e.getPhotoCheminStockage() == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Aucune photo pour cet employé.");
        }
        Resource r = storage.charger(e.getPhotoCheminStockage());
        return new ProfilService.PhotoTelechargement(r, e.getPhotoTypeMime());
    }

    private Employe charger(Long id) {
        return repository.findById(id).orElseThrow(() -> RessourceIntrouvableException.of("Employe", id));
    }
}
