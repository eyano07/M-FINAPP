package com.mbsc.finapp.controller;

import com.mbsc.finapp.dto.messagerie.AgentResponse;
import com.mbsc.finapp.dto.messagerie.ConversationResponse;
import com.mbsc.finapp.dto.messagerie.EnvoiMessageRequest;
import com.mbsc.finapp.dto.messagerie.MessageResponse;
import com.mbsc.finapp.dto.messagerie.MessagerieResumeResponse;
import com.mbsc.finapp.dto.messagerie.NonLusResponse;
import com.mbsc.finapp.service.MessagerieService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Messagerie interne (29/11/2026), ouverte à tout agent actif : fil général commun et conversations privées, ces
 * dernières désignées par l'interlocuteur de l'agent connecté (voir {@link MessagerieService}).
 */
@RestController
@RequestMapping("/messagerie")
@RequiredArgsConstructor
public class MessagerieController {

    private final MessagerieService service;

    /** Liste de gauche : fil général et conversations privées, avec leurs non-lus. */
    @GetMapping
    public MessagerieResumeResponse resume() {
        return service.resume();
    }

    @GetMapping("/non-lus")
    public NonLusResponse nonLus() {
        return service.nonLus();
    }

    @GetMapping("/agents")
    public List<AgentResponse> agents() {
        return service.agents();
    }

    // --- Fil général -------------------------------------------------------------------------------------------------

    @GetMapping("/fil")
    public List<MessageResponse> fil(@RequestParam(required = false) Long avant,
                                     @RequestParam(required = false) Long apres) {
        return service.fil(avant, apres);
    }

    @PostMapping("/fil")
    public MessageResponse envoyerFil(@Valid @RequestBody EnvoiMessageRequest requete) {
        return service.envoyerFil(requete.contenu());
    }

    @PostMapping("/fil/lu")
    public void marquerFilLu() {
        service.marquerFilLu();
    }

    // --- Conversations privées ---------------------------------------------------------------------------------------

    @GetMapping("/conversations")
    public List<ConversationResponse> conversations() {
        return service.conversations();
    }

    @GetMapping("/prives/{agentId}/agent")
    public AgentResponse agent(@PathVariable Long agentId) {
        return service.agent(agentId);
    }

    @GetMapping("/prives/{agentId}")
    public List<MessageResponse> messagesAvec(@PathVariable Long agentId,
                                              @RequestParam(required = false) Long avant,
                                              @RequestParam(required = false) Long apres) {
        return service.messagesAvec(agentId, avant, apres);
    }

    @PostMapping("/prives/{agentId}")
    public MessageResponse envoyerA(@PathVariable Long agentId, @Valid @RequestBody EnvoiMessageRequest requete) {
        return service.envoyerA(agentId, requete.contenu());
    }

    @PostMapping("/prives/{agentId}/lu")
    public void marquerLuAvec(@PathVariable Long agentId) {
        service.marquerLuAvec(agentId);
    }
}
