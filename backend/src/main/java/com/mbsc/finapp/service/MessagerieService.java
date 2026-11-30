package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.MessagerieConversation;
import com.mbsc.finapp.domain.MessagerieLectureFil;
import com.mbsc.finapp.domain.MessagerieMessage;
import com.mbsc.finapp.domain.User;
import com.mbsc.finapp.domain.enums.TypeNotification;
import com.mbsc.finapp.dto.messagerie.AgentResponse;
import com.mbsc.finapp.dto.messagerie.ConversationResponse;
import com.mbsc.finapp.dto.messagerie.EvenementMessagerie;
import com.mbsc.finapp.dto.messagerie.MessageResponse;
import com.mbsc.finapp.dto.messagerie.MessagerieResumeResponse;
import com.mbsc.finapp.dto.messagerie.NonLusResponse;
import com.mbsc.finapp.exception.RessourceIntrouvableException;
import com.mbsc.finapp.repository.MessagerieConversationRepository;
import com.mbsc.finapp.repository.MessagerieLectureFilRepository;
import com.mbsc.finapp.repository.MessagerieMessageRepository;
import com.mbsc.finapp.repository.UserRepository;
import com.mbsc.finapp.security.CurrentUserProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Messagerie interne (29/11/2026) : un fil général commun à tous les agents actifs, comme un groupe, et des
 * conversations privées entre deux agents. Messages en texte seul.
 *
 * <ul>
 *   <li>Seuls les agents actifs participent : un compte désactivé n'écrit plus et ne peut plus être contacté.</li>
 *   <li>Une conversation privée n'est visible que de ses deux participants : elle est toujours désignée par
 *   l'interlocuteur de l'agent connecté ({@code /messagerie/prives/{agent}}), jamais par son identifiant, si bien
 *   qu'aucun agent ne peut atteindre la conversation de deux autres.</li>
 *   <li>Chaque nouveau message notifie ses destinataires (jamais son auteur), une seule fois tant qu'ils n'ont pas
 *   ouvert la conversation ; il s'affiche en direct par le flux temps réel des notifications (événement
 *   {@code messagerie}).</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class MessagerieService {

    /** Page de la messagerie. */
    public static final String PAGE_MESSAGERIE = "/messagerie";
    /** Lien des notifications du fil général (sur téléphone, la page s'ouvre alors sur le fil plutôt que sur la liste). */
    public static final String LIEN_FIL = PAGE_MESSAGERIE + "?canal=fil";
    /** Taille d'une page de messages. */
    static final int PAGE = 50;
    static final int LONGUEUR_MAX = 4000;
    static final String EVENEMENT = "messagerie";

    private final MessagerieMessageRepository messages;
    private final MessagerieConversationRepository conversations;
    private final MessagerieLectureFilRepository lecturesFil;
    private final UserRepository utilisateurs;
    private final CurrentUserProvider courant;
    private final NotificationService notifications;
    private final MessagerieGroupeService groupes;

    /** Lien des notifications d'une conversation privée, vu par le destinataire : la conversation avec l'auteur. */
    public static String lienPrive(Long auteurId) {
        return PAGE_MESSAGERIE + "?avec=" + auteurId;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Liste de gauche, agents, non-lus
    // ---------------------------------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public MessagerieResumeResponse resume() {
        User moi = moiActif();
        List<MessagerieMessage> dernierFil = messages.derniersDuFil(PageRequest.of(0, 1));
        return new MessagerieResumeResponse(
            dernierFil.isEmpty() ? null : MessageResponse.from(dernierFil.get(0)),
            nonLusFil(moi.getId()),
            mesConversations(moi.getId()),
            groupes.mesGroupes(moi.getId()),
            MessagerieGroupeService.peutCreer(moi));
    }

    @Transactional(readOnly = true)
    public List<ConversationResponse> conversations() {
        return mesConversations(moiActif().getId());
    }

    /** Agents actifs que l'on peut contacter (soi-même exclu). */
    @Transactional(readOnly = true)
    public List<AgentResponse> agents() {
        Long moi = moiActif().getId();
        return utilisateurs.findByActifTrueOrderByPrenomAscNomAsc().stream()
            .filter(u -> !u.getId().equals(moi))
            .map(AgentResponse::from)
            .toList();
    }

    @Transactional(readOnly = true)
    public NonLusResponse nonLus() {
        Long moi = courant.requireUserId();
        long fil = nonLusFil(moi);
        long prives = messages.nonLusParConversation(moi).stream().mapToLong(r -> ((Number) r[1]).longValue()).sum();
        long deGroupes = groupes.nonLus(moi);
        return new NonLusResponse(fil, prives, deGroupes, fil + prives + deGroupes);
    }

    private List<ConversationResponse> mesConversations(Long moi) {
        List<MessagerieConversation> liste = conversations.mesConversations(moi);
        if (liste.isEmpty()) return List.of();
        Map<Long, Long> nonLus = new HashMap<>();
        for (Object[] r : messages.nonLusParConversation(moi)) {
            nonLus.put(((Number) r[0]).longValue(), ((Number) r[1]).longValue());
        }
        Map<Long, MessagerieMessage> derniers = messages.derniersMessages(liste.stream().map(MessagerieConversation::getId).toList())
            .stream().collect(Collectors.toMap(m -> m.getConversation().getId(), Function.identity()));
        return liste.stream()
            .filter(c -> derniers.containsKey(c.getId()))   // conversation ouverte sans message : rien à montrer
            .map(c -> new ConversationResponse(c.getId(), AgentResponse.from(c.interlocuteur(moi)),
                MessageResponse.from(derniers.get(c.getId())), nonLus.getOrDefault(c.getId(), 0L)))
            .toList();
    }

    private long nonLusFil(Long moi) {
        long dernierLu = lecturesFil.findById(moi).map(MessagerieLectureFil::getDernierLuId).orElse(0L);
        return messages.nonLusFil(moi, dernierLu);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Fil général
    // ---------------------------------------------------------------------------------------------------------------

    /**
     * Messages du fil général, du plus ancien au plus récent : les {@value #PAGE} derniers, ceux d'avant {@code avant}
     * (remonter l'historique) ou ceux d'après {@code apres} (rattrapage).
     */
    @Transactional(readOnly = true)
    public List<MessageResponse> fil(Long avant, Long apres) {
        moiActif();
        return chronologique(messages.fil(borneApres(apres), borneAvant(avant), PageRequest.of(0, PAGE)));
    }

    @Transactional
    public MessageResponse envoyerFil(String contenu) {
        return envoyerFil(contenu, List.of());
    }

    /** Message du fil général ; les agents mentionnés (« @Prénom Nom ») reçoivent une notification à leur nom. */
    @Transactional
    public MessageResponse envoyerFil(String contenu, java.util.Collection<Long> mentions) {
        User moi = moiActif();
        String texte = texte(contenu);
        List<User> actifs = utilisateurs.findByActifTrueOrderByPrenomAscNomAsc();
        java.util.Set<User> mentionnes = MessagerieMentions.retenir(mentions, actifs, moi.getId(), texte);
        MessagerieMessage m = messages.save(MessagerieMessage.builder().auteur(moi).contenu(texte)
            .mentions(new java.util.LinkedHashSet<>(mentionnes)).build());
        if (m.getEnvoyeLe() == null) m.setEnvoyeLe(Instant.now());
        // Ses propres messages ne comptent jamais dans ses non-lus (nonLusFil exclut l'auteur).
        MessageResponse reponse = MessageResponse.from(m);

        MessagerieMentions.notifier(notifications, mentionnes, moi, "dans le fil général", texte, LIEN_FIL);
        java.util.Set<Long> idsMentionnes = mentionnes.stream().map(User::getId).collect(Collectors.toSet());
        List<User> destinataires = actifs.stream()
            .filter(u -> !u.getId().equals(moi.getId()) && !idsMentionnes.contains(u.getId()))
            .toList();
        String nom = AgentResponse.nomAffiche(moi);
        notifications.notifierSansDoublon(destinataires, TypeNotification.MESSAGE, "Nouveau message dans le fil général",
            nom + " : " + apercu(m.getContenu()), LIEN_FIL);

        // En direct : tous les onglets connectés, auteur compris (ses autres onglets).
        EvenementMessagerie evenement = new EvenementMessagerie(EvenementMessagerie.FIL, null, reponse);
        apresCommit(() -> notifications.utilisateursConnectes()
            .forEach(id -> notifications.pousserEvenement(id, EVENEMENT, evenement)));
        return reponse;
    }

    /** Le fil général est lu jusqu'à son dernier message ; ses notifications non lues le deviennent. */
    @Transactional
    public void marquerFilLu() {
        Long moi = moiActif().getId();
        long dernier = messages.dernierIdFil();
        MessagerieLectureFil lecture = lecturesFil.findById(moi)
            .orElseGet(() -> MessagerieLectureFil.builder().utilisateurId(moi).build());
        lecture.setDernierLuId(Math.max(lecture.getDernierLuId(), dernier));
        lecture.setLuLe(Instant.now());
        lecturesFil.save(lecture);
        notifications.marquerLuesParLien(moi, TypeNotification.MESSAGE, LIEN_FIL);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Conversations privées (désignées par l'interlocuteur)
    // ---------------------------------------------------------------------------------------------------------------

    /** Messages de la conversation avec cet agent (vide si elle n'a pas encore commencé). */
    @Transactional(readOnly = true)
    public List<MessageResponse> messagesAvec(Long agentId, Long avant, Long apres) {
        User moi = moiActif();
        return conversationAvec(moi, agentId)
            .map(c -> chronologique(messages.conversation(c.getId(), borneApres(apres), borneAvant(avant), PageRequest.of(0, PAGE))))
            .orElse(List.of());
    }

    /** L'interlocuteur d'une conversation, même désactivé depuis (pour l'en-tête de la conversation). */
    @Transactional(readOnly = true)
    public AgentResponse agent(Long agentId) {
        moiActif();
        return utilisateurs.findById(agentId).map(AgentResponse::from)
            .orElseThrow(() -> new RessourceIntrouvableException("Agent introuvable."));
    }

    @Transactional
    public MessageResponse envoyerA(Long agentId, String contenu) {
        User moi = moiActif();
        String texte = texte(contenu);
        if (moi.getId().equals(agentId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vous ne pouvez pas vous écrire à vous-même.");
        }
        User autre = utilisateurs.findById(agentId)
            .filter(User::isActif)
            .orElseThrow(() -> new RessourceIntrouvableException("Agent introuvable ou désactivé."));

        MessagerieConversation c = conversationAvec(moi, agentId).orElseGet(() -> conversations.save(nouvelle(moi, autre)));
        MessagerieMessage m = messages.save(MessagerieMessage.builder().conversation(c).auteur(moi).contenu(texte).build());
        if (m.getEnvoyeLe() == null) m.setEnvoyeLe(Instant.now());
        c.setDateDernierMessage(m.getEnvoyeLe());
        c.marquerLuPar(moi.getId(), m.getId());   // son propre message est lu
        conversations.save(c);
        MessageResponse reponse = MessageResponse.from(m);

        notifications.notifierSansDoublon(List.of(autre), TypeNotification.MESSAGE,
            "Message de " + AgentResponse.nomAffiche(moi), apercu(m.getContenu()), lienPrive(moi.getId()));

        // En direct : les deux participants seulement, chacun voyant la conversation « avec » l'autre.
        Long moiId = moi.getId();
        apresCommit(() -> {
            notifications.pousserEvenement(autre.getId(), EVENEMENT,
                new EvenementMessagerie(EvenementMessagerie.PRIVE, moiId, reponse));
            notifications.pousserEvenement(moiId, EVENEMENT,
                new EvenementMessagerie(EvenementMessagerie.PRIVE, agentId, reponse));
        });
        return reponse;
    }

    /** La conversation avec cet agent est lue jusqu'à son dernier message ; ses notifications non lues le deviennent. */
    @Transactional
    public void marquerLuAvec(Long agentId) {
        User moi = moiActif();
        conversationAvec(moi, agentId).ifPresent(c -> {
            c.marquerLuPar(moi.getId(), messages.dernierIdConversation(c.getId()));
            conversations.save(c);
        });
        notifications.marquerLuesParLien(moi.getId(), TypeNotification.MESSAGE, lienPrive(agentId));
    }

    private java.util.Optional<MessagerieConversation> conversationAvec(User moi, Long agentId) {
        if (agentId == null || agentId.equals(moi.getId())) return java.util.Optional.empty();
        long a = Math.min(moi.getId(), agentId);
        long b = Math.max(moi.getId(), agentId);
        return conversations.findByUtilisateurAIdAndUtilisateurBId(a, b)
            .filter(c -> c.concerne(moi.getId()));   // garde-fou : jamais la conversation de deux autres agents
    }

    private static MessagerieConversation nouvelle(User moi, User autre) {
        boolean moiPremier = moi.getId() < autre.getId();
        return MessagerieConversation.builder()
            .utilisateurA(moiPremier ? moi : autre)
            .utilisateurB(moiPremier ? autre : moi)
            .build();
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Outils
    // ---------------------------------------------------------------------------------------------------------------

    /** Agent connecté, à condition qu'il soit actif : seuls les agents actifs participent. */
    private User moiActif() {
        User moi = courant.requireUser();
        if (moi == null || !moi.isActif()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Seuls les agents actifs participent à la messagerie.");
        }
        return moi;
    }

    static String texte(String contenu) {
        String t = contenu == null ? "" : contenu.strip();
        if (t.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le message est vide.");
        if (t.length() > LONGUEUR_MAX) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le message dépasse 4 000 caractères.");
        }
        return t;
    }

    /** Début du message pour la notification, sur une ligne. */
    static String apercu(String contenu) {
        String t = contenu.replaceAll("\\s+", " ").strip();
        return t.length() <= 140 ? t : t.substring(0, 139).stripTrailing() + "…";
    }

    private static long borneApres(Long apres) {
        return apres == null ? 0L : apres;
    }

    private static long borneAvant(Long avant) {
        return avant == null ? Long.MAX_VALUE : avant;
    }

    static List<MessageResponse> chronologique(List<MessagerieMessage> plusRecentsDabord) {
        List<MessageResponse> liste = new ArrayList<>(plusRecentsDabord.stream().map(MessageResponse::from).toList());
        Collections.reverse(liste);
        return liste;
    }

    /** Exécute après la validation de la transaction (le message est alors lisible par les autres), sinon tout de suite. */
    static void apresCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }
}
