package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.Employe;
import com.mbsc.finapp.domain.User;
import com.mbsc.finapp.repository.EmployeRepository;
import com.mbsc.finapp.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Lien entre un compte utilisateur et un agent (fiche employé), 19/12/2026 : au plus un agent par utilisateur et un
 * utilisateur par agent. Il se pose depuis la création ou la modification d'un utilisateur (ADMIN) comme depuis la
 * fiche employé (DRH) ; chaque écran propose alors de reprendre les données de l'autre côté.
 */
@Service
@RequiredArgsConstructor
public class LienUtilisateurAgentService {

    private final EmployeRepository employes;
    private final UserRepository users;

    /** Agent proposé à l'écran des utilisateurs, avec le compte qui lui est éventuellement déjà rattaché. */
    public record AgentLiable(Long id, String matricule, String nomComplet, String poste, String affectation,
                              String email, String telephone, boolean actif, Long utilisateurId) {}

    /** Utilisateur proposé sur la fiche employé, avec l'agent qui lui est éventuellement déjà rattaché. */
    public record UtilisateurLiable(Long id, String identifiant, String prenom, String nom, String telephone,
                                    String emailNotification, String fonction, String affectation, boolean actif,
                                    Long employeId) {}

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public List<AgentLiable> agents() {
        return employes.findAll().stream()
            .sorted(Comparator.comparing(Employe::getNomComplet, String.CASE_INSENSITIVE_ORDER))
            .map(e -> new AgentLiable(e.getId(), e.getMatricule(), e.getNomComplet(), e.getPoste(), e.getAffectation(),
                e.getEmail(), e.getTelephone(), e.isActif(), e.getUtilisateurId()))
            .toList();
    }

    @PreAuthorize("hasAnyRole('RESP_DRH', 'ADMIN')")
    @Transactional(readOnly = true)
    public List<UtilisateurLiable> utilisateurs() {
        Map<Long, Long> agentParUtilisateur = employes.findAll().stream()
            .filter(e -> e.getUtilisateurId() != null)
            .collect(Collectors.toMap(Employe::getUtilisateurId, Employe::getId, (a, b) -> a));
        return users.findAll().stream()
            .sorted(Comparator.comparing((User u) -> ((u.getPrenom() == null ? "" : u.getPrenom()) + " "
                + (u.getNom() == null ? "" : u.getNom())).trim(), String.CASE_INSENSITIVE_ORDER))
            .map(u -> new UtilisateurLiable(u.getId(), u.getEmail(), u.getPrenom(), u.getNom(), u.getTelephone(),
                u.getEmailNotification(), u.getFonction(), u.getAffectation(), u.isActif(),
                agentParUtilisateur.get(u.getId())))
            .toList();
    }

    /**
     * Depuis l'écran des utilisateurs : rattache l'agent {@code employeId} au compte (null = détacher). Un autre agent
     * déjà rattaché à ce compte est détaché ; un agent déjà rattaché à un autre compte est refusé.
     */
    @Transactional
    public void lierDepuisUtilisateur(Long userId, Long employeId) {
        employes.findAll().stream()
            .filter(e -> userId.equals(e.getUtilisateurId()) && !e.getId().equals(employeId))
            .forEach(e -> { e.setUtilisateurId(null); employes.save(e); });
        if (employeId == null) {
            return;
        }
        Employe e = employes.findById(employeId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Agent introuvable."));
        if (e.getUtilisateurId() != null && !e.getUtilisateurId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "L'agent " + e.getNomComplet() + " est déjà rattaché à un autre utilisateur.");
        }
        e.setUtilisateurId(userId);
        employes.saveAndFlush(e);
    }

    /**
     * Depuis la fiche employé : vérifie que le compte {@code userId} existe et n'est pas déjà rattaché à un autre agent,
     * puis le pose sur la fiche (null = détacher).
     */
    @Transactional
    public void lierDepuisAgent(Employe e, Long userId) {
        if (userId == null) {
            e.setUtilisateurId(null);
            return;
        }
        if (!users.existsById(userId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Utilisateur introuvable.");
        }
        employes.findAll().stream()
            .filter(autre -> userId.equals(autre.getUtilisateurId()) && !autre.getId().equals(e.getId()))
            .findFirst()
            .ifPresent(autre -> {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ce compte utilisateur est déjà rattaché à l'agent " + autre.getNomComplet() + ".");
            });
        e.setUtilisateurId(userId);
    }

}
