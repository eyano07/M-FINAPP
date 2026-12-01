package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.MessagerieGroupe;
import com.mbsc.finapp.domain.MessagerieGroupeMembre;
import com.mbsc.finapp.domain.MessagerieMessage;
import com.mbsc.finapp.domain.Role;
import com.mbsc.finapp.domain.User;
import com.mbsc.finapp.domain.enums.RoleType;
import com.mbsc.finapp.domain.enums.TypeNotification;
import com.mbsc.finapp.dto.messagerie.AgentResponse;
import com.mbsc.finapp.dto.messagerie.EvenementMessagerie;
import com.mbsc.finapp.dto.messagerie.GroupeRequest;
import com.mbsc.finapp.dto.messagerie.GroupeResponse;
import com.mbsc.finapp.dto.messagerie.GroupeResumeResponse;
import com.mbsc.finapp.dto.messagerie.MessageResponse;
import com.mbsc.finapp.exception.RessourceIntrouvableException;
import com.mbsc.finapp.repository.MessagerieGroupeRepository;
import com.mbsc.finapp.repository.MessagerieMessageRepository;
import com.mbsc.finapp.repository.UserRepository;
import com.mbsc.finapp.security.CurrentUserProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Groupes de discussion de la messagerie interne (30/11/2026, V176).
 *
 * <ul>
 *   <li>Seuls le DFIN et le DA créent un groupe : un nom, un objectif et les agents actifs qu'ils choisissent ; le
 *   créateur en fait toujours partie.</li>
 *   <li>Seuls les membres voient le groupe, lisent ses messages et y écrivent ; pour tout autre agent, il n'existe pas.</li>
 *   <li>Son créateur, ou un DFIN ou DA membre, en change le nom, l'objectif et les membres, ou le supprime ; un membre
 *   peut le quitter (sauf son créateur, qui le supprime).</li>
 *   <li>Chaque message notifie les membres (une fois tant qu'ils n'ont pas ouvert le groupe) ; un membre mentionné
 *   (« @Prénom Nom ») reçoit une notification à son nom.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class MessagerieGroupeService {

    /** Rôles qui créent des groupes. */
    static final Set<RoleType> CREATEURS = EnumSet.of(RoleType.DFIN, RoleType.DA);

    private final MessagerieGroupeRepository groupes;
    private final MessagerieMessageRepository messages;
    private final UserRepository utilisateurs;
    private final CurrentUserProvider courant;
    private final NotificationService notifications;

    /** Lien des notifications d'un groupe. */
    public static String lienGroupe(Long groupeId) {
        return MessagerieService.PAGE_MESSAGERIE + "?groupe=" + groupeId;
    }

    static boolean peutCreer(User u) {
        return u != null && u.getRoles() != null
            && u.getRoles().stream().map(Role::getNom).anyMatch(CREATEURS::contains);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Liste et non-lus (pour la liste de gauche de MessagerieService)
    // ---------------------------------------------------------------------------------------------------------------

    List<GroupeResumeResponse> mesGroupes(Long moi) {
        List<MessagerieGroupe> liste = groupes.mesGroupes(moi);
        if (liste.isEmpty()) return List.of();
        Map<Long, Long> nonLus = nonLusParGroupe(moi);
        Map<Long, MessagerieMessage> derniers = messages.derniersMessagesGroupes(liste.stream().map(MessagerieGroupe::getId).toList())
            .stream().collect(Collectors.toMap(m -> m.getGroupe().getId(), Function.identity()));
        return liste.stream()
            .map(g -> new GroupeResumeResponse(g.getId(), g.getNom(), g.getObjectif(), g.getMembres().size(),
                derniers.containsKey(g.getId()) ? MessageResponse.from(derniers.get(g.getId())) : null,
                nonLus.getOrDefault(g.getId(), 0L)))
            .toList();
    }

    long nonLus(Long moi) {
        return nonLusParGroupe(moi).values().stream().mapToLong(Long::longValue).sum();
    }

    private Map<Long, Long> nonLusParGroupe(Long moi) {
        Map<Long, Long> res = new HashMap<>();
        for (Object[] r : messages.nonLusParGroupe(moi)) {
            res.put(((Number) r[0]).longValue(), ((Number) r[1]).longValue());
        }
        return res;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Création, modification, suppression
    // ---------------------------------------------------------------------------------------------------------------

    @Transactional
    public GroupeResponse creer(GroupeRequest requete) {
        User moi = moiActif();
        if (!peutCreer(moi)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Seuls le DFIN et le DA créent des groupes de discussion.");
        }
        MessagerieGroupe g = MessagerieGroupe.builder()
            .nom(requete.nom().strip())
            .objectif(requete.objectif().strip())
            .createur(moi)
            .build();
        Set<User> membres = membresChoisis(requete.membres(), moi, g);
        membres.forEach(u -> g.getMembres().add(MessagerieGroupeMembre.builder().groupe(g).utilisateur(u).build()));
        MessagerieGroupe enregistre = groupes.save(g);
        annoncerAjout(enregistre, membres, moi);
        return detail(enregistre, moi);
    }

    @Transactional
    public GroupeResponse modifier(Long groupeId, GroupeRequest requete) {
        User moi = moiActif();
        MessagerieGroupe g = groupeDe(moi, groupeId);
        exigerModifiable(g, moi);
        g.setNom(requete.nom().strip());
        g.setObjectif(requete.objectif().strip());

        Set<User> voulus = membresChoisis(requete.membres(), moi, g);
        Set<Long> idsVoulus = voulus.stream().map(User::getId).collect(Collectors.toSet());
        Set<Long> actuels = g.getMembres().stream().map(m -> m.getUtilisateur().getId()).collect(Collectors.toSet());
        g.getMembres().removeIf(m -> !idsVoulus.contains(m.getUtilisateur().getId()));
        List<User> ajoutes = voulus.stream().filter(u -> !actuels.contains(u.getId())).toList();
        ajoutes.forEach(u -> g.getMembres().add(MessagerieGroupeMembre.builder().groupe(g).utilisateur(u).build()));
        MessagerieGroupe enregistre = groupes.save(g);
        annoncerAjout(enregistre, ajoutes, moi);
        return detail(enregistre, moi);
    }

    @Transactional
    public void supprimer(Long groupeId) {
        User moi = moiActif();
        MessagerieGroupe g = groupeDe(moi, groupeId);
        exigerModifiable(g, moi);
        List<Long> membres = g.getMembres().stream().map(m -> m.getUtilisateur().getId()).toList();
        groupes.delete(g);
        membres.forEach(id -> notifications.marquerLuesParLien(id, TypeNotification.MESSAGE, lienGroupe(groupeId)));
        signaler(membres, groupeId, null);
    }

    /** Un membre quitte le groupe (son créateur le supprime plutôt). */
    @Transactional
    public void quitter(Long groupeId) {
        User moi = moiActif();
        MessagerieGroupe g = groupeDe(moi, groupeId);
        if (g.getCreateur() != null && g.getCreateur().getId().equals(moi.getId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Vous avez créé ce groupe : supprimez-le plutôt que de le quitter.");
        }
        g.getMembres().removeIf(m -> m.getUtilisateur().getId().equals(moi.getId()));
        groupes.save(g);
        notifications.marquerLuesParLien(moi.getId(), TypeNotification.MESSAGE, lienGroupe(groupeId));
    }

    @Transactional(readOnly = true)
    public GroupeResponse detail(Long groupeId) {
        User moi = moiActif();
        return detail(groupeDe(moi, groupeId), moi);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Messages
    // ---------------------------------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<MessageResponse> messages(Long groupeId, Long avant, Long apres) {
        User moi = moiActif();
        MessagerieGroupe g = groupeDe(moi, groupeId);
        return MessagerieService.chronologique(messages.groupe(g.getId(), apres == null ? 0L : apres,
            avant == null ? Long.MAX_VALUE : avant, PageRequest.of(0, MessagerieService.PAGE)));
    }

    @Transactional
    public MessageResponse envoyer(Long groupeId, String contenu, Collection<Long> mentions) {
        User moi = moiActif();
        String texte = MessagerieService.texte(contenu);
        MessagerieGroupe g = groupeDe(moi, groupeId);
        List<User> actifs = g.getMembres().stream().map(MessagerieGroupeMembre::getUtilisateur).filter(User::isActif).toList();
        Set<User> mentionnes = MessagerieMentions.retenir(mentions, actifs, moi.getId(), texte);

        MessagerieMessage m = messages.save(MessagerieMessage.builder()
            .groupe(g).auteur(moi).contenu(texte).mentions(new LinkedHashSet<>(mentionnes)).build());
        if (m.getEnvoyeLe() == null) m.setEnvoyeLe(Instant.now());
        g.setDateDernierMessage(m.getEnvoyeLe());
        g.membre(moi.getId()).ifPresent(mb -> mb.marquerLu(m.getId()));   // son propre message est lu
        groupes.save(g);
        MessageResponse reponse = MessageResponse.from(m);

        String lien = lienGroupe(g.getId());
        Set<Long> idsMentionnes = mentionnes.stream().map(User::getId).collect(Collectors.toSet());
        MessagerieMentions.notifier(notifications, mentionnes, moi, "dans « " + g.getNom() + " »", texte, lien);
        List<User> autres = actifs.stream()
            .filter(u -> !u.getId().equals(moi.getId()) && !idsMentionnes.contains(u.getId()))
            .toList();
        notifications.notifierSansDoublon(autres, TypeNotification.MESSAGE, "Nouveau message dans « " + g.getNom() + " »",
            AgentResponse.nomAffiche(moi) + " : " + MessagerieService.apercu(texte), lien);

        signaler(actifs.stream().map(User::getId).toList(), g.getId(), reponse);
        return reponse;
    }

    /** Le groupe est lu jusqu'à son dernier message ; ses notifications non lues le deviennent. */
    @Transactional
    public void marquerLu(Long groupeId) {
        User moi = moiActif();
        MessagerieGroupe g = groupeDe(moi, groupeId);
        long dernier = messages.dernierIdGroupe(g.getId());
        g.membre(moi.getId()).ifPresent(mb -> mb.marquerLu(dernier));
        groupes.save(g);
        notifications.marquerLuesParLien(moi.getId(), TypeNotification.MESSAGE, lienGroupe(g.getId()));
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Outils
    // ---------------------------------------------------------------------------------------------------------------

    /** Le groupe, s'il existe et que cet agent en est membre ; sinon « introuvable » (rien n'en est révélé). */
    private MessagerieGroupe groupeDe(User moi, Long groupeId) {
        return groupes.findById(groupeId)
            .filter(g -> g.estMembre(moi.getId()))
            .orElseThrow(() -> new RessourceIntrouvableException("Groupe introuvable."));
    }

    static boolean modifiable(MessagerieGroupe g, User moi) {
        boolean createur = g.getCreateur() != null && g.getCreateur().getId().equals(moi.getId());
        return createur || (peutCreer(moi) && g.estMembre(moi.getId()));
    }

    private static void exigerModifiable(MessagerieGroupe g, User moi) {
        if (!modifiable(g, moi)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Seuls le créateur du groupe, le DFIN ou le DA modifient ce groupe.");
        }
    }

    /**
     * Membres retenus : les agents actifs choisis, l'agent qui enregistre et le créateur du groupe (s'il est actif) ;
     * un membre déjà présent mais désactivé depuis reste dans le groupe tant qu'on ne le retire pas.
     */
    private Set<User> membresChoisis(Collection<Long> ids, User moi, MessagerieGroupe g) {
        Set<Long> deja = g.getMembres().stream().map(m -> m.getUtilisateur().getId()).collect(Collectors.toSet());
        Map<Long, User> res = new java.util.LinkedHashMap<>();   // par identifiant : jamais deux fois le même agent
        res.put(moi.getId(), moi);
        if (g.getCreateur() != null && g.getCreateur().isActif()) res.putIfAbsent(g.getCreateur().getId(), g.getCreateur());
        for (Long id : ids == null ? List.<Long>of() : ids) {
            if (id == null || res.containsKey(id)) continue;
            User u = utilisateurs.findById(id)
                .filter(x -> x.isActif() || deja.contains(x.getId()))
                .orElseThrow(() -> new RessourceIntrouvableException("Agent introuvable ou désactivé (n° " + id + ")."));
            res.put(id, u);
        }
        if (res.size() < 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choisissez au moins un autre membre.");
        }
        return new LinkedHashSet<>(res.values());
    }

    /** Les nouveaux membres (sauf l'auteur) sont prévenus, et leur liste se met à jour en direct. */
    private void annoncerAjout(MessagerieGroupe g, Collection<User> ajoutes, User auteur) {
        List<User> prevenus = ajoutes.stream().filter(u -> !u.getId().equals(auteur.getId()) && u.isActif()).toList();
        notifications.notifierSansDoublon(prevenus, TypeNotification.MESSAGE, "Vous avez été ajouté au groupe « " + g.getNom() + " »",
            AgentResponse.nomAffiche(auteur) + " vous a ajouté. Objectif : " + MessagerieService.apercu(g.getObjectif()),
            lienGroupe(g.getId()));
        signaler(g.getMembres().stream().map(m -> m.getUtilisateur().getId()).toList(), g.getId(), null);
    }

    /** Événement temps réel aux membres : un nouveau message, ou {@code null} quand le groupe lui-même a changé. */
    private void signaler(Collection<Long> destinataires, Long groupeId, MessageResponse message) {
        EvenementMessagerie evenement = new EvenementMessagerie(EvenementMessagerie.GROUPE, groupeId, message);
        List<Long> ids = List.copyOf(destinataires);
        MessagerieService.apresCommit(() -> ids.forEach(id -> notifications.pousserEvenement(id, MessagerieService.EVENEMENT, evenement)));
    }

    private GroupeResponse detail(MessagerieGroupe g, User moi) {
        List<AgentResponse> membres = g.getMembres().stream()
            .map(m -> AgentResponse.from(m.getUtilisateur()))
            .sorted(Comparator.comparing(AgentResponse::nom, String.CASE_INSENSITIVE_ORDER))
            .toList();
        return new GroupeResponse(g.getId(), g.getNom(), g.getObjectif(),
            g.getCreateur() == null ? null : AgentResponse.from(g.getCreateur()), g.getCreeLe(), membres, modifiable(g, moi));
    }

    private User moiActif() {
        User moi = courant.requireUser();
        if (moi == null || !moi.isActif()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Seuls les agents actifs participent à la messagerie.");
        }
        return moi;
    }
}
