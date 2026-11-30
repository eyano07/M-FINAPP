package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.MessagerieConversation;
import com.mbsc.finapp.domain.MessagerieLectureFil;
import com.mbsc.finapp.domain.MessagerieMessage;
import com.mbsc.finapp.domain.Notification;
import com.mbsc.finapp.domain.User;
import com.mbsc.finapp.domain.enums.TypeNotification;
import com.mbsc.finapp.dto.messagerie.ConversationResponse;
import com.mbsc.finapp.dto.messagerie.MessageResponse;
import com.mbsc.finapp.dto.messagerie.NonLusResponse;
import com.mbsc.finapp.exception.RessourceIntrouvableException;
import com.mbsc.finapp.repository.MessagerieConversationRepository;
import com.mbsc.finapp.repository.MessagerieLectureFilRepository;
import com.mbsc.finapp.repository.MessagerieMessageRepository;
import com.mbsc.finapp.repository.NotificationRepository;
import com.mbsc.finapp.repository.UserRepository;
import com.mbsc.finapp.security.CurrentUserProvider;
import com.mbsc.finapp.service.push.PushService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Messagerie interne : une conversation privée n'est visible que de ses deux participants, les non-lus ne comptent
 * jamais ses propres messages, et chaque message notifie ses destinataires sans jamais notifier son auteur.
 */
class MessagerieServiceTest {

    private MessagerieMessageRepository messages;
    private MessagerieConversationRepository conversations;
    private MessagerieLectureFilRepository lectures;
    private UserRepository utilisateurs;
    private CurrentUserProvider courant;
    private NotificationService notifications;
    private MessagerieService service;

    private final User alice = agent(1L, "Alice", "Mbuyi", true);
    private final User bruno = agent(2L, "Bruno", "Kasongo", true);
    private final User chloe = agent(3L, "Chloé", "Ilunga", true);
    private final User david = agent(4L, "David", "Tshala", false);

    private static User agent(Long id, String prenom, String nom, boolean actif) {
        return User.builder().id(id).prenom(prenom).nom(nom).email(prenom.toLowerCase() + "@mbsc.cd").actif(actif).build();
    }

    @BeforeEach
    void preparer() {
        messages = mock(MessagerieMessageRepository.class);
        conversations = mock(MessagerieConversationRepository.class);
        lectures = mock(MessagerieLectureFilRepository.class);
        utilisateurs = mock(UserRepository.class);
        courant = mock(CurrentUserProvider.class);
        notifications = mock(NotificationService.class);
        service = new MessagerieService(messages, conversations, lectures, utilisateurs, courant, notifications,
            mock(MessagerieGroupeService.class));

        when(utilisateurs.findByActifTrueOrderByPrenomAscNomAsc()).thenReturn(List.of(alice, bruno, chloe));
        for (User u : List.of(alice, bruno, chloe, david)) {
            when(utilisateurs.findById(u.getId())).thenReturn(Optional.of(u));
        }
        when(messages.save(any())).thenAnswer(i -> {
            MessagerieMessage m = i.getArgument(0);
            if (m.getId() == null) m.setId(100L);
            m.setEnvoyeLe(Instant.parse("2026-11-29T10:00:00Z"));
            return m;
        });
        when(conversations.save(any())).thenAnswer(i -> {
            MessagerieConversation c = i.getArgument(0);
            if (c.getId() == null) c.setId(50L);
            return c;
        });
    }

    private void connecte(User u) {
        when(courant.requireUser()).thenReturn(u);
        when(courant.requireUserId()).thenReturn(u.getId());
    }

    private MessagerieConversation conversation(Long id, User a, User b) {
        return MessagerieConversation.builder().id(id).utilisateurA(a).utilisateurB(b).build();
    }

    // --- Visibilité des conversations privées ------------------------------------------------------------------------

    @Test
    void une_conversation_privee_est_cherchee_par_la_paire_de_l_agent_connecte() {
        MessagerieConversation ab = conversation(9L, alice, bruno);
        when(conversations.findByUtilisateurAIdAndUtilisateurBId(1L, 2L)).thenReturn(Optional.of(ab));
        MessagerieMessage m = MessagerieMessage.builder().id(5L).conversation(ab).auteur(alice).contenu("Bonjour").build();
        when(messages.conversation(eq(9L), anyLong(), anyLong(), any())).thenReturn(List.of(m));

        connecte(bruno);
        assertThat(service.messagesAvec(1L, null, null)).extracting(MessageResponse::contenu).containsExactly("Bonjour");

        // Chloé, qui demande « sa » conversation avec Alice, ne tombe jamais sur celle d'Alice et Bruno.
        connecte(chloe);
        assertThat(service.messagesAvec(1L, null, null)).isEmpty();
        verify(conversations).findByUtilisateurAIdAndUtilisateurBId(1L, 3L);
    }

    @Test
    void une_conversation_de_deux_autres_agents_n_est_jamais_rendue() {
        // Garde-fou : même si le dépôt renvoyait une conversation étrangère, elle reste invisible.
        when(conversations.findByUtilisateurAIdAndUtilisateurBId(1L, 3L)).thenReturn(Optional.of(conversation(9L, alice, bruno)));
        connecte(chloe);

        assertThat(service.messagesAvec(1L, null, null)).isEmpty();
        verify(messages, never()).conversation(anyLong(), anyLong(), anyLong(), any());
    }

    @Test
    void la_liste_des_conversations_montre_l_interlocuteur_et_les_non_lus() {
        MessagerieConversation ab = conversation(9L, alice, bruno);
        when(conversations.mesConversations(2L)).thenReturn(List.of(ab));
        List<Object[]> nonLus = new ArrayList<>();
        nonLus.add(new Object[]{9L, 3L});
        when(messages.nonLusParConversation(2L)).thenReturn(nonLus);
        when(messages.derniersMessages(List.of(9L))).thenReturn(List.of(
            MessagerieMessage.builder().id(7L).conversation(ab).auteur(alice).contenu("Tu passes ?").build()));
        connecte(bruno);

        List<ConversationResponse> liste = service.conversations();

        assertThat(liste).hasSize(1);
        assertThat(liste.get(0).interlocuteur().nom()).isEqualTo("Alice Mbuyi");
        assertThat(liste.get(0).nonLus()).isEqualTo(3L);
        assertThat(liste.get(0).dernierMessage().contenu()).isEqualTo("Tu passes ?");
    }

    // --- Non-lus -----------------------------------------------------------------------------------------------------

    @Test
    void les_non_lus_additionnent_le_fil_apres_la_derniere_lecture_et_les_conversations() {
        when(lectures.findById(2L)).thenReturn(Optional.of(MessagerieLectureFil.builder().utilisateurId(2L).dernierLuId(40L).build()));
        when(messages.nonLusFil(2L, 40L)).thenReturn(4L);
        List<Object[]> parConversation = new ArrayList<>();
        parConversation.add(new Object[]{9L, 2L});
        parConversation.add(new Object[]{11L, 1L});
        when(messages.nonLusParConversation(2L)).thenReturn(parConversation);
        connecte(bruno);

        NonLusResponse n = service.nonLus();

        assertThat(n.fil()).isEqualTo(4L);
        assertThat(n.prives()).isEqualTo(3L);
        assertThat(n.total()).isEqualTo(7L);
    }

    @Test
    void sans_lecture_tout_le_fil_compte_a_partir_du_debut() {
        when(lectures.findById(2L)).thenReturn(Optional.empty());
        when(messages.nonLusFil(2L, 0L)).thenReturn(12L);
        when(messages.nonLusParConversation(2L)).thenReturn(List.of());
        connecte(bruno);

        assertThat(service.nonLus().total()).isEqualTo(12L);
    }

    @Test
    void ouvrir_le_fil_avance_la_lecture_et_eteint_ses_notifications() {
        when(lectures.findById(2L)).thenReturn(Optional.of(MessagerieLectureFil.builder().utilisateurId(2L).dernierLuId(40L).build()));
        when(messages.dernierIdFil()).thenReturn(55L);
        connecte(bruno);

        service.marquerFilLu();

        ArgumentCaptor<MessagerieLectureFil> lecture = ArgumentCaptor.forClass(MessagerieLectureFil.class);
        verify(lectures).save(lecture.capture());
        assertThat(lecture.getValue().getDernierLuId()).isEqualTo(55L);
        verify(notifications).marquerLuesParLien(2L, TypeNotification.MESSAGE, "/messagerie?canal=fil");
    }

    @Test
    void envoyer_un_message_prive_le_compte_lu_pour_son_auteur_seulement() {
        connecte(alice);
        when(conversations.findByUtilisateurAIdAndUtilisateurBId(1L, 2L)).thenReturn(Optional.empty());

        service.envoyerA(2L, "Bonjour Bruno");

        ArgumentCaptor<MessagerieConversation> c = ArgumentCaptor.forClass(MessagerieConversation.class);
        verify(conversations, org.mockito.Mockito.atLeastOnce()).save(c.capture());
        MessagerieConversation enregistree = c.getValue();
        assertThat(enregistree.getUtilisateurA()).isSameAs(alice);
        assertThat(enregistree.getUtilisateurB()).isSameAs(bruno);
        assertThat(enregistree.dernierLuPar(1L)).isEqualTo(100L);
        assertThat(enregistree.dernierLuPar(2L)).isZero();
    }

    // --- Notifications -------------------------------------------------------------------------------------------------

    @Test
    void un_message_du_fil_notifie_tous_les_agents_actifs_sauf_son_auteur() {
        connecte(bruno);

        service.envoyerFil("  Réunion à 15 h  ");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<User>> destinataires = ArgumentCaptor.forClass(Collection.class);
        ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
        verify(notifications).notifierSansDoublon(destinataires.capture(), eq(TypeNotification.MESSAGE),
            eq("Nouveau message dans le fil général"), message.capture(), eq("/messagerie?canal=fil"));
        assertThat(destinataires.getValue()).containsExactlyInAnyOrder(alice, chloe);
        assertThat(message.getValue()).isEqualTo("Bruno Kasongo : Réunion à 15 h");
    }

    @Test
    void un_message_prive_ne_notifie_que_son_destinataire() {
        connecte(alice);
        when(conversations.findByUtilisateurAIdAndUtilisateurBId(1L, 3L)).thenReturn(Optional.of(conversation(12L, alice, chloe)));

        service.envoyerA(3L, "Peux-tu valider ma note ?");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<User>> destinataires = ArgumentCaptor.forClass(Collection.class);
        verify(notifications).notifierSansDoublon(destinataires.capture(), eq(TypeNotification.MESSAGE),
            eq("Message de Alice Mbuyi"), eq("Peux-tu valider ma note ?"), eq("/messagerie?avec=1"));
        assertThat(destinataires.getValue()).containsExactly(chloe);
    }

    @Test
    void on_n_ecrit_ni_a_soi_meme_ni_a_un_agent_desactive_ni_un_message_vide() {
        connecte(alice);
        assertThatThrownBy(() -> service.envoyerA(1L, "Moi")).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> service.envoyerA(4L, "David ?")).isInstanceOf(RessourceIntrouvableException.class);
        assertThatThrownBy(() -> service.envoyerFil("   ")).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> service.envoyerFil("x".repeat(4001))).isInstanceOf(ResponseStatusException.class);
        verify(messages, never()).save(any());
    }

    @Test
    void un_agent_desactive_ne_participe_plus() {
        connecte(david);
        assertThatThrownBy(() -> service.envoyerFil("Bonjour")).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> service.fil(null, null)).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void une_seule_notification_non_lue_par_personne_et_par_conversation() {
        NotificationRepository repo = mock(NotificationRepository.class);
        when(repo.destinatairesAvecNonLue(TypeNotification.MESSAGE, "/messagerie")).thenReturn(new HashSet<>(Set.of(1L)));
        when(repo.save(any())).thenAnswer(i -> i.getArgument(0));
        NotificationService vrai = new NotificationService(repo, utilisateurs, courant, mock(MailNotificationService.class),
            mock(PushService.class));

        int creees = vrai.notifierSansDoublon(List.of(alice, chloe, chloe), TypeNotification.MESSAGE, "Titre", "Message", "/messagerie");

        // Alice a déjà une notification non lue du fil : rien de plus ; Chloé n'en reçoit qu'une.
        assertThat(creees).isEqualTo(1);
        ArgumentCaptor<Notification> n = ArgumentCaptor.forClass(Notification.class);
        verify(repo).save(n.capture());
        assertThat(n.getValue().getDestinataire()).isSameAs(chloe);
        assertThat(n.getValue().getLien()).isEqualTo("/messagerie");
    }

    // --- Mentions dans le fil général --------------------------------------------------------------------------------

    @Test
    @SuppressWarnings("unchecked")
    void une_mention_du_fil_notifie_l_agent_mentionne_a_son_nom() {
        connecte(alice);
        ArgumentCaptor<MessagerieMessage> enregistre = ArgumentCaptor.forClass(MessagerieMessage.class);

        // Bruno est mentionné ; Chloé est demandée mais sa mention a été effacée du texte ; Alice ne se mentionne pas.
        MessageResponse r = service.envoyerFil("@Bruno Kasongo tu valides ?", List.of(2L, 3L, 1L));

        verify(messages).save(enregistre.capture());
        assertThat(enregistre.getValue().getMentions()).extracting(User::getId).containsExactly(2L);
        assertThat(r.mentions()).extracting(m -> m.nom()).containsExactly("Bruno Kasongo");
        verify(notifications).notifierUtilisateur(eq(bruno), eq(TypeNotification.MESSAGE),
            eq("Alice Mbuyi vous a mentionné dans le fil général"), eq("@Bruno Kasongo tu valides ?"),
            eq(MessagerieService.LIEN_FIL), eq(null));
        // Les autres reçoivent la notification ordinaire, sans Bruno (déjà prévenu) ni l'auteur.
        ArgumentCaptor<Collection<User>> destinataires = ArgumentCaptor.forClass(Collection.class);
        verify(notifications).notifierSansDoublon(destinataires.capture(), eq(TypeNotification.MESSAGE), any(), any(),
            eq(MessagerieService.LIEN_FIL));
        assertThat(destinataires.getValue()).extracting(User::getId).containsExactly(3L);
    }
}
