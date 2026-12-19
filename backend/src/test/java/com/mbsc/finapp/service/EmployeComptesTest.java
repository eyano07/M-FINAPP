package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.CompteOHADA;
import com.mbsc.finapp.domain.Employe;
import com.mbsc.finapp.domain.enums.TypeCompte;
import com.mbsc.finapp.dto.drh.EmployeRequest;
import com.mbsc.finapp.dto.drh.EmployeResponse;
import com.mbsc.finapp.repository.CompteOHADARepository;
import com.mbsc.finapp.repository.EmployeRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Comptes de paie de la fiche employé (audit DRH du 15/11/2026, D-02, D-03 et D-06). */
class EmployeComptesTest {

    private final EmployeRepository employes = mock(EmployeRepository.class);
    private final CompteOHADARepository comptes = mock(CompteOHADARepository.class);
    private static ParametresEntrepriseService parametresAvecPrefixe() {
        ParametresEntrepriseService p = org.mockito.Mockito.mock(ParametresEntrepriseService.class);
        org.mockito.Mockito.when(p.obtenirEntite()).thenReturn(
            com.mbsc.finapp.domain.ParametresEntreprise.builder().nom("Test").prefixeMatricule("ABC").build());
        return p;
    }

    private final EmployeService service = new EmployeService(employes, comptes, org.mockito.Mockito.mock(LienUtilisateurAgentService.class), parametresAvecPrefixe());

    private final CompteOHADA collectif = CompteOHADA.builder().id(1L).numero("42211")
        .libelle("Personnel, rémunérations dues — salaires nets").type(TypeCompte.PASSIF).classe(4).build();
    private final CompteOHADA avances = CompteOHADA.builder().id(2L).numero("4211")
        .libelle("Personnel, avances").type(TypeCompte.ACTIF).classe(4).build();

    private final CompteOHADA prets = CompteOHADA.builder().id(3L).numero("2728")
        .libelle("Autres prêts (frais d'études)").type(TypeCompte.ACTIF).classe(2).build();

    EmployeComptesTest() {
        when(comptes.findByNumero("42211")).thenReturn(Optional.of(collectif));
        when(comptes.findByNumero("4211")).thenReturn(Optional.of(avances));
        when(comptes.findByNumero("2728")).thenReturn(Optional.of(prets));
        Set<String> pris = Set.of("422111", "422112", "42111", "27281");
        when(comptes.existsByNumero(anyString())).thenAnswer(i -> pris.contains(i.<String>getArgument(0)));
        when(comptes.save(any(CompteOHADA.class))).thenAnswer(i -> i.getArgument(0));
        when(employes.save(any(Employe.class))).thenAnswer(i -> i.getArgument(0));
    }

    private static EmployeRequest requete(String nom, String comptePret) {
        return new EmployeRequest(nom, null, null, null, null, null, null, null, new BigDecimal("500"), null, 0,
            null, 0, BigDecimal.ZERO, true, false, false, comptePret, null);
    }

    @Test
    void leMatriculePrendLePrefixeDefiniParLAdministrateur() {
        org.mockito.Mockito.when(employes.dernierSuffixeMatricule("ABC")).thenReturn(4);
        assertThat(service.creer(requete("Jean Kabila", null)).matricule()).isEqualTo("ABC-005");
    }

    @Test
    void sansPrefixeConfigureLaCreationEstRefusee() {
        ParametresEntrepriseService sansPrefixe = org.mockito.Mockito.mock(ParametresEntrepriseService.class);
        org.mockito.Mockito.when(sansPrefixe.obtenirEntite())
            .thenReturn(com.mbsc.finapp.domain.ParametresEntreprise.builder().nom("Test").build());
        EmployeService sans = new EmployeService(employes, comptes,
            org.mockito.Mockito.mock(LienUtilisateurAgentService.class), sansPrefixe);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> sans.creer(requete("Jean Kabila", null)))
            .isInstanceOf(com.mbsc.finapp.exception.TransitionInvalideException.class)
            .hasMessageContaining("préfixe du matricule");
    }

    @Test
    void creationOuvreLeCompteDeLAgentAuPremierNumeroLibre() {
        EmployeResponse r = service.creer(requete("Jean Kabila", null));

        assertThat(r.compteRemuneration()).isEqualTo("422113");
        ArgumentCaptor<CompteOHADA> compte = ArgumentCaptor.forClass(CompteOHADA.class);
        verify(comptes, org.mockito.Mockito.times(3)).save(compte.capture());
        CompteOHADA c = compte.getAllValues().get(0);
        assertThat(c.getLibelle()).isEqualTo("Rémunérations dues : Jean Kabila");
        assertThat(c.getParent()).isSameAs(collectif);
        assertThat(c.getType()).isEqualTo(TypeCompte.PASSIF);
        assertThat(c.getClasse()).isEqualTo(4);
        assertThat(c.isImputable()).isTrue();
        assertThat(c.isActif()).isTrue();
        assertThat(c.isManuel()).isTrue();
    }

    /** D-06 : la création ouvre aussi le compte d'avances de l'agent sous 4211, au premier numéro libre. */
    @Test
    void creationOuvreLeCompteDAvancesSous4211() {
        EmployeResponse r = service.creer(requete("Jean Kabila", null));

        assertThat(r.compteAvance()).isEqualTo("42112");
        ArgumentCaptor<CompteOHADA> compte = ArgumentCaptor.forClass(CompteOHADA.class);
        verify(comptes, org.mockito.Mockito.times(3)).save(compte.capture());
        CompteOHADA c = compte.getAllValues().get(1);
        assertThat(c.getNumero()).isEqualTo("42112");
        assertThat(c.getLibelle()).isEqualTo("Avances : Jean Kabila");
        assertThat(c.getParent()).isSameAs(avances);
        assertThat(c.getType()).isEqualTo(TypeCompte.ACTIF);
        assertThat(c.isImputable()).isTrue();
        assertThat(c.isActif()).isTrue();
    }

    @Test
    void lIntituleDuCompteSuitLeNomDeLAgent() {
        CompteOHADA compteAgent = CompteOHADA.builder().numero("422111").libelle("Rémunérations dues : Ancien")
            .parent(collectif).build();
        CompteOHADA compteAvance = CompteOHADA.builder().numero("42111").libelle("Avances : Ancien")
            .parent(avances).build();
        when(comptes.findByNumero("422111")).thenReturn(Optional.of(compteAgent));
        when(comptes.findByNumero("42111")).thenReturn(Optional.of(compteAvance));
        Employe e = Employe.builder().id(5L).matricule("MBSC-005").nomComplet("Ancien").compteRemuneration("422111")
            .compteAvance("42111").comptePret("27281").build();
        when(employes.findById(5L)).thenReturn(Optional.of(e));

        service.modifier(5L, requete("Nouveau Nom", null));

        assertThat(compteAgent.getLibelle()).isEqualTo("Rémunérations dues : Nouveau Nom");
        assertThat(compteAvance.getLibelle()).isEqualTo("Avances : Nouveau Nom");
        assertThat(e.getCompteRemuneration()).isEqualTo("422111");
        verify(comptes, never()).save(any(CompteOHADA.class));
    }

    /** La création ouvre aussi le compte de prêt de l'agent sous 2728, au premier numéro libre ; la saisie est ignorée. */
    @Test
    void creationOuvreLeCompteDePretSous2728() {
        EmployeResponse r = service.creer(requete("Jean Kabila", "2762"));

        assertThat(r.comptePret()).isEqualTo("27282");
        ArgumentCaptor<CompteOHADA> compte = ArgumentCaptor.forClass(CompteOHADA.class);
        verify(comptes, org.mockito.Mockito.times(3)).save(compte.capture());
        CompteOHADA c = compte.getAllValues().get(2);
        assertThat(c.getLibelle()).isEqualTo("Prêts : Jean Kabila");
        assertThat(c.getParent()).isSameAs(prets);
        assertThat(c.getClasse()).isEqualTo(2);
        assertThat(c.isImputable()).isTrue();
    }

    /** Une fiche sans compte de prêt en reçoit un à sa modification ; un compte existant est renommé. */
    @Test
    void modificationOuvreOuRenommeLeCompteDePret() {
        CompteOHADA comptePret = CompteOHADA.builder().numero("27281").libelle("Prêts : Ancien").parent(prets).build();
        when(comptes.findByNumero("27281")).thenReturn(Optional.of(comptePret));
        Employe e = Employe.builder().id(6L).matricule("MBSC-006").nomComplet("Ancien").compteRemuneration("422111")
            .compteAvance("42111").comptePret("27281").build();
        when(employes.findById(6L)).thenReturn(Optional.of(e));
        Employe sans = Employe.builder().id(7L).matricule("MBSC-007").nomComplet("Sans").compteRemuneration("422112")
            .compteAvance("42111").build();
        when(employes.findById(7L)).thenReturn(Optional.of(sans));

        service.modifier(6L, requete("Nouveau Nom", null));
        service.modifier(7L, requete("Sans", null));

        assertThat(comptePret.getLibelle()).isEqualTo("Prêts : Nouveau Nom");
        assertThat(e.getComptePret()).isEqualTo("27281");
        assertThat(sans.getComptePret()).isEqualTo("27282");
    }

    /** Le collectif 42211 supprimé du plan comptable est recréé sous 4221 avant d'ouvrir le compte de l'agent. */
    @Test
    void collectifAbsentRecreeSousSonParent() {
        CompteOHADA parent = CompteOHADA.builder().id(9L).numero("4221").libelle("Personnel — appointements et salaires")
            .type(TypeCompte.PASSIF).classe(4).build();
        when(comptes.findByNumero("42211")).thenReturn(Optional.empty());
        when(comptes.findByNumero("4221")).thenReturn(Optional.of(parent));

        EmployeResponse r = service.creer(requete("Jean Kabila", null));

        assertThat(r.compteRemuneration()).isEqualTo("422113");
        ArgumentCaptor<CompteOHADA> compte = ArgumentCaptor.forClass(CompteOHADA.class);
        verify(comptes, org.mockito.Mockito.times(4)).save(compte.capture());
        CompteOHADA recree = compte.getAllValues().get(0);
        assertThat(recree.getNumero()).isEqualTo("42211");
        assertThat(recree.getParent()).isSameAs(parent);
        assertThat(compte.getAllValues().get(1).getParent()).isSameAs(recree);
    }
}
