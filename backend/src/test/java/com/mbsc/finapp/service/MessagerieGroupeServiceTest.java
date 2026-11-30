package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.MessagerieGroupe;
import com.mbsc.finapp.domain.MessagerieGroupeMembre;
import com.mbsc.finapp.domain.MessagerieMessage;
import com.mbsc.finapp.domain.Role;
import com.mbsc.finapp.domain.User;
import com.mbsc.finapp.domain.enums.RoleType;
import com.mbsc.finapp.domain.enums.TypeNotification;
import com.mbsc.finapp.dto.messagerie.GroupeRequest;
import com.mbsc.finapp.dto.messagerie.GroupeResponse;
import com.mbsc.finapp.dto.messagerie.AgentResponse;
import com.mbsc.finapp.exception.RessourceIntrouvableException;
import com.mbsc.finapp.repository.MessagerieGroupeRepository;
import com.mbsc.finapp.repository.MessagerieMessageRepository;
import com.mbsc.finapp.repository.UserRepository;
import com.mbsc.finapp.security.CurrentUserProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Groupes de discussion : seuls le DFIN et le DA les créent, seuls leurs membres les voient et y écrivent, et une
 * mention « @Prénom Nom » ne vise qu'un membre dont le nom figure dans le texte.
 */
class MessagerieGroupeServiceTest {

    private MessagerieGroupeRepository groupes;
    private MessagerieMessageRepository messages;
    private UserRepository utilisateurs;
    private CurrentUserProvider courant;
    private NotificationService notifications;
    private MessagerieGroupeService service;

    private final User dfin = agent(1L, "Béatrice", "Kabila", true, RoleType.DFIN);
    private final User comptable = agent(2L, "Carl", "Mutombo", true, RoleType.COMPTABLE);
    private final User caissier = agent(3L, "Marie", "Sefu", true, RoleType.CAISSIER);
    private final User da = agent(4L, "Robert", "Kalala", true, RoleType.DA);
    private final User inactif = agent(5L, "Paul", "Ngoy", false, RoleType.COMPTABLE);

    private static User agent(Long id, String prenom, String nom, boolean actif, RoleType role) {
        Set<Role> roles = new HashSet<>();
        roles.add(Role.builder().id(id).nom(role).build());
        return User.builder().id(id).prenom(prenom).nom(nom).email(prenom.toLowerCase() + "@mbsc.cd").actif(actif)
            .roles(roles).build();
    }

    @BeforeEach
    void preparer() {
        groupes = mock(MessagerieGroupeRepository.class);
        messages = mock(MessagerieMessageRepository.class);
        utilisateurs = mock(UserRepository.class);
        courant = mock(CurrentUserProvider.class);
        notifications = mock(NotificationService.class);
        service = new MessagerieGroupeService(groupes, messages, utilisateurs, courant, notifications);
        for (User u : List.of(dfin, comptable, caissier, da, inactif)) {
            when(utilisateurs.findById(u.getId())).thenReturn(Optional.of(u));
        }
        when(groupes.save(any())).thenAnswer(i -> {
            MessagerieGroupe g = i.getArgument(0);
            if (g.getId() == null) g.setId(20L);
            return g;
        });
        when(messages.save(any())).thenAnswer(i -> {
            MessagerieMessage m = i.getArgument(0);
            if (m.getId() == null) m.setId(300L);
            m.setEnvoyeLe(Instant.parse("2026-11-30T09:00:00Z"));
            return m;
        });
    }

    private void connecte(User u) {
        when(courant.requireUser()).thenReturn(u);
        when(courant.requireUserId()).thenReturn(u.getId());
    }

    private MessagerieGroupe groupe(User createur, User... membres) {
        MessagerieGroupe g = MessagerieGroupe.builder().id(20L).nom("Clôture 2026").objectif("Préparer la clôture")
            .createur(createur).build();
        for (User u : membres) g.getMembres().add(MessagerieGroupeMembre.builder().groupe(g).utilisateur(u).build());
        when(groupes.findById(20L)).thenReturn(Optional.of(g));
        return g;
    }

    @Test
    void le_dfin_cree_un_groupe_avec_nom_objectif_et_membres_choisis() {
        connecte(dfin);
        GroupeResponse g = service.creer(new GroupeRequest(" Clôture 2026 ", "Préparer la clôture", List.of(2L, 3L, 2L)));

        assertThat(g.nom()).isEqualTo("Clôture 2026");
        assertThat(g.objectif()).isEqualTo("Préparer la clôture");
        assertThat(g.membres()).extracting(AgentResponse::id).containsExactlyInAnyOrder(1L, 2L, 3L);
        assertThat(g.modifiable()).isTrue();
        ArgumentCaptor<Collection<User>> prevenus = captureur();
        verify(notifications).notifierSansDoublon(prevenus.capture(), eq(TypeNotification.MESSAGE),
            eq("Vous avez été ajouté au groupe « Clôture 2026 »"), any(), eq("/messagerie?groupe=20"));
        assertThat(prevenus.getValue()).extracting(User::getId).containsExactlyInAnyOrder(2L, 3L);
    }

    @Test
    void le_da_cree_aussi_un_groupe_mais_pas_le_comptable() {
        connecte(da);
        assertThat(service.creer(new GroupeRequest("Direction", "Arbitrages", List.of(1L))).membres()).hasSize(2);

        connecte(comptable);
        assertThatThrownBy(() -> service.creer(new GroupeRequest("Compta", "Saisie", List.of(3L))))
            .isInstanceOf(ResponseStatusException.class).hasMessageContaining("DFIN et le DA");
    }

    @Test
    void un_groupe_sans_autre_membre_ou_avec_un_agent_desactive_est_refuse() {
        connecte(dfin);
        assertThatThrownBy(() -> service.creer(new GroupeRequest("Seul", "Rien", List.of(1L))))
            .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> service.creer(new GroupeRequest("Avec Paul", "Rien", List.of(5L))))
            .isInstanceOf(RessourceIntrouvableException.class);
    }

    @Test
    void un_agent_hors_du_groupe_ne_le_voit_pas_et_n_y_ecrit_pas() {
        groupe(dfin, dfin, comptable);
        connecte(caissier);

        assertThatThrownBy(() -> service.messages(20L, null, null)).isInstanceOf(RessourceIntrouvableException.class);
        assertThatThrownBy(() -> service.envoyer(20L, "Bonjour", List.of())).isInstanceOf(RessourceIntrouvableException.class);
        assertThatThrownBy(() -> service.detail(20L)).isInstanceOf(RessourceIntrouvableException.class);
        verify(messages, never()).save(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void une_mention_vise_un_membre_et_les_autres_recoivent_la_notification_ordinaire() {
        groupe(dfin, dfin, comptable, caissier);
        connecte(comptable);

        // Robert (DA) n'est pas membre : sa mention est ignorée, même si son nom figure dans le texte.
        var r = service.envoyer(20L, "@Marie Sefu et @Robert Kalala, merci de vérifier", List.of(3L, 4L));

        assertThat(r.mentions()).extracting(m -> m.id()).containsExactly(3L);
        verify(notifications).notifierUtilisateur(eq(caissier), eq(TypeNotification.MESSAGE),
            eq("Carl Mutombo vous a mentionné dans « Clôture 2026 »"), any(), eq("/messagerie?groupe=20"), eq(null));
        verify(notifications, never()).notifierUtilisateur(eq(da), any(), any(), any(), any(), any());
        ArgumentCaptor<Collection<User>> autres = captureur();
        verify(notifications).notifierSansDoublon(autres.capture(), eq(TypeNotification.MESSAGE),
            eq("Nouveau message dans « Clôture 2026 »"), any(), eq("/messagerie?groupe=20"));
        assertThat(autres.getValue()).extracting(User::getId).containsExactly(1L);
    }

    @Test
    void seul_le_createur_ou_un_dfin_da_membre_modifie_le_groupe() {
        groupe(dfin, dfin, comptable, da);
        connecte(comptable);
        assertThatThrownBy(() -> service.modifier(20L, new GroupeRequest("X", "Y", List.of(1L))))
            .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> service.supprimer(20L)).isInstanceOf(ResponseStatusException.class);

        // Le DA membre retire le comptable et ajoute le caissier ; le créateur reste membre.
        connecte(da);
        GroupeResponse g = service.modifier(20L, new GroupeRequest("Clôture", "Nouvel objectif", List.of(3L)));
        assertThat(g.membres()).extracting(AgentResponse::id).containsExactlyInAnyOrder(1L, 3L, 4L);
        assertThat(g.objectif()).isEqualTo("Nouvel objectif");
    }

    @Test
    void un_membre_quitte_le_groupe_mais_pas_son_createur() {
        MessagerieGroupe g = groupe(dfin, dfin, comptable);
        connecte(comptable);
        service.quitter(20L);
        assertThat(g.estMembre(2L)).isFalse();

        connecte(dfin);
        assertThatThrownBy(() -> service.quitter(20L)).isInstanceOf(ResponseStatusException.class);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static ArgumentCaptor<Collection<User>> captureur() {
        return (ArgumentCaptor) ArgumentCaptor.forClass(Collection.class);
    }
}
