package com.mbsc.finapp.dto.admin;

import com.mbsc.finapp.security.IdentifiantConnexion;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Corps de la requête POST /admin/users — création d'un utilisateur.
 *
 * <p>telephone/fonction/affectation sont optionnels (tous les comptes n'en
 * ont pas besoin, ex. ADMIN) ; renseignés, ils alimentent le papier à
 * en-tête individuel de cet utilisateur — voir PapierEnteteService. Permet
 * à l'ADMIN de préremplir le téléphone d'un nouvel employé qui ne s'est pas
 * encore connecté pour le renseigner lui-même (voir aussi /profil, la même
 * donnée en auto-service).</p>
 *
 * <p>{@code email} est l'identifiant de connexion : une adresse e-mail OU un
 * nom d'utilisateur (ex. dfin_bruno) — voir {@link IdentifiantConnexion}. Le
 * champ garde son nom pour les clients existants. Les courriels, eux, ne
 * partent qu'à {@code emailNotification}.</p>
 */
public record UserCreateRequest(
    @NotBlank @Size(max = 100) String nom,
    @NotBlank @Size(max = 100) String prenom,
    @NotBlank
    @Pattern(regexp = IdentifiantConnexion.MOTIF_CREATION, message = IdentifiantConnexion.MESSAGE_CREATION)
    String email,
    @NotBlank @Size(min = 8, max = 100) String motDePasse,
    // Vide/absent autorise : chiffres, espaces et + - ( ) uniquement (meme regle que ProfilUpdateRequest).
    @Pattern(regexp = "^[0-9+()\\-\\s]{0,30}$", message = "Numero de telephone invalide")
    String telephone,
    // Facultatif ; vide = pas d'envoi par e-mail.
    @jakarta.validation.constraints.Email @Size(max = 150) String emailNotification,
    @Size(max = 100) String fonction,
    @Size(max = 100) String affectation,
    @NotEmpty List<String> roles,
    /** Agent (fiche employé) rattaché à ce compte ; null = aucun. */
    Long employeId
) {}
