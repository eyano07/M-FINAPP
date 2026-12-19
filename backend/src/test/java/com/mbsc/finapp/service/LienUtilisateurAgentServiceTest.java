package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.Employe;
import com.mbsc.finapp.repository.EmployeRepository;
import com.mbsc.finapp.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/** Lien utilisateur ↔ agent (19/12/2026) : au plus un agent par utilisateur et un utilisateur par agent. */
class LienUtilisateurAgentServiceTest {

    private final EmployeRepository employes = mock(EmployeRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final LienUtilisateurAgentService service = new LienUtilisateurAgentService(employes, users);

    private static Employe agent(long id, Long userId) {
        Employe e = Employe.builder().matricule("MBSC-00" + id).nomComplet("Agent " + id).build();
        e.setId(id);
        e.setUtilisateurId(userId);
        return e;
    }

    @Test
    void lierDepuisUtilisateurDetacheLAncienAgentEtRattacheLeNouveau() {
        Employe ancien = agent(1, 10L), nouveau = agent(2, null);
        when(employes.findAll()).thenReturn(List.of(ancien, nouveau));
        when(employes.findById(2L)).thenReturn(Optional.of(nouveau));

        service.lierDepuisUtilisateur(10L, 2L);

        assertThat(ancien.getUtilisateurId()).isNull();
        assertThat(nouveau.getUtilisateurId()).isEqualTo(10L);
    }

    @Test
    void agentDejaRattacheAUnAutreUtilisateurEstRefuse() {
        Employe pris = agent(2, 11L);
        when(employes.findAll()).thenReturn(List.of(pris));
        when(employes.findById(2L)).thenReturn(Optional.of(pris));

        assertThatThrownBy(() -> service.lierDepuisUtilisateur(10L, 2L)).isInstanceOf(ResponseStatusException.class);
        assertThat(pris.getUtilisateurId()).isEqualTo(11L);
    }

    @Test
    void depuisLaFicheUnCompteDejaRattacheAUnAutreAgentEstRefuse() {
        when(users.existsById(10L)).thenReturn(true);
        when(employes.findAll()).thenReturn(List.of(agent(1, 10L)));
        Employe nouveau = agent(2, null);

        assertThatThrownBy(() -> service.lierDepuisAgent(nouveau, 10L)).isInstanceOf(ResponseStatusException.class);

        service.lierDepuisAgent(nouveau, null);
        assertThat(nouveau.getUtilisateurId()).isNull();
    }
}
