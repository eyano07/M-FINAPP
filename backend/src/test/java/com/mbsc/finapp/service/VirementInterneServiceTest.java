package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.CompteOHADA;
import com.mbsc.finapp.domain.EtablissementTresorerie;
import com.mbsc.finapp.domain.TransactionBancaire;
import com.mbsc.finapp.domain.TransactionCaisse;
import com.mbsc.finapp.domain.User;
import com.mbsc.finapp.domain.enums.SensTransaction;
import com.mbsc.finapp.domain.enums.TypeEtablissement;
import com.mbsc.finapp.repository.EcritureGrandLivreRepository;
import com.mbsc.finapp.security.CurrentUserProvider;
import com.mbsc.finapp.service.VirementInterneService.SensVirement;
import com.mbsc.finapp.service.VirementInterneService.VirementRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Virement interne banque <-> caisse par le compte 585 (03/12/2026). */
class VirementInterneServiceTest {

    private final CompteOHADA c585 = CompteOHADA.builder().id(585L).numero("585").libelle("Virements de fonds").build();
    private final CompteOHADA c5215 = CompteOHADA.builder().id(5215L).numero("5215").libelle("Banque — Equity Bank").build();
    private final EtablissementTresorerie equity = EtablissementTresorerie.builder().id(1L).nom("Equity Bank")
        .type(TypeEtablissement.BANQUE).compte(c5215).build();

    private EcritureComptableService comptabilite;
    private EcritureGrandLivreRepository ecritures;
    private VirementInterneService service;
    private NotificationService notifications;

    @BeforeEach
    void preparer() {
        comptabilite = mock(EcritureComptableService.class);
        when(comptabilite.compteParNumero("585")).thenReturn(c585);
        when(comptabilite.enregistrerBancaire(any(), any(), any(), anyString(), isNull())).thenAnswer(i -> i.getArgument(0));
        when(comptabilite.enregistrer(any(TransactionCaisse.class), any(), anyString())).thenAnswer(i -> i.getArgument(0));
        EtablissementTresorerieService etablissements = mock(EtablissementTresorerieService.class);
        when(etablissements.requireEtablissement(1L, TypeEtablissement.BANQUE)).thenReturn(equity);
        ecritures = mock(EcritureGrandLivreRepository.class);
        ReferenceGenerator refs = mock(ReferenceGenerator.class);
        when(refs.pourTransaction()).thenReturn("TRX-2026-000010");
        when(refs.pourTransactionBancaire()).thenReturn("TRB-2026-000010");
        CurrentUserProvider courant = mock(CurrentUserProvider.class);
        when(courant.requireUser()).thenReturn(User.builder().id(9L).email("caissier_ms").build());
        notifications = mock(NotificationService.class);
        service = new VirementInterneService(comptabilite, etablissements, ecritures, refs, mock(ConversionDeviseService.class),
            courant, notifications);
    }

    @Test
    void banque_vers_caisse_retire_de_la_banque_et_alimente_la_caisse_par_585() {
        when(ecritures.soldePourCompte("5215")).thenReturn(new BigDecimal("7000"));
        var r = service.virer(new VirementRequest(SensVirement.BANQUE_VERS_CAISSE, 1L, new BigDecimal("6000"), "10668214", null));

        ArgumentCaptor<TransactionBancaire> tb = ArgumentCaptor.forClass(TransactionBancaire.class);
        verify(comptabilite).enregistrerBancaire(tb.capture(), same(c5215), same(c585), anyString(), isNull());
        assertThat(tb.getValue().getSens()).isEqualTo(SensTransaction.DECAISSEMENT);   // D 585 / C 5215
        ArgumentCaptor<TransactionCaisse> tc = ArgumentCaptor.forClass(TransactionCaisse.class);
        verify(comptabilite).enregistrer(tc.capture(), same(c585), anyString());
        assertThat(tc.getValue().getSens()).isEqualTo(SensTransaction.ENCAISSEMENT);   // D 571 / C 585
        assertThat(tc.getValue().getMontant()).isEqualByComparingTo("6000");
        assertThat(r.libelleCaisse()).isEqualTo("Appro. caisse — chèque N° 10668214 (Equity Bank)");
        assertThat(r.libelleBanque()).isEqualTo("Retrait fond — chèque N° 10668214 (Equity Bank)");
        for (com.mbsc.finapp.domain.enums.RoleType role : java.util.List.of(com.mbsc.finapp.domain.enums.RoleType.DFIN,
                com.mbsc.finapp.domain.enums.RoleType.COMPTABLE, com.mbsc.finapp.domain.enums.RoleType.DA)) {
            verify(notifications).notifierRole(eq(role), any(), eq("Approvisionnement de la caisse"), anyString(), eq("/caisse"), isNull());
        }
    }

    @Test
    void caisse_vers_banque_verse_la_caisse_en_banque_par_585() {
        when(ecritures.soldePourCompte("571")).thenReturn(new BigDecimal("500"));
        service.virer(new VirementRequest(SensVirement.CAISSE_VERS_BANQUE, 1L, new BigDecimal("400"), "B-77", null));

        ArgumentCaptor<TransactionCaisse> tc = ArgumentCaptor.forClass(TransactionCaisse.class);
        verify(comptabilite).enregistrer(tc.capture(), same(c585), eq("Versement en banque — bordereau N° B-77 (Equity Bank)"));
        assertThat(tc.getValue().getSens()).isEqualTo(SensTransaction.DECAISSEMENT);   // D 585 / C 571
        ArgumentCaptor<TransactionBancaire> tb = ArgumentCaptor.forClass(TransactionBancaire.class);
        verify(comptabilite).enregistrerBancaire(tb.capture(), same(c5215), same(c585), anyString(), isNull());
        assertThat(tb.getValue().getSens()).isEqualTo(SensTransaction.ENCAISSEMENT);   // D 5215 / C 585
    }

    @Test
    void le_compte_qui_donne_doit_avoir_le_solde() {
        when(ecritures.soldePourCompte("5215")).thenReturn(new BigDecimal("100"));
        assertThatThrownBy(() -> service.virer(new VirementRequest(SensVirement.BANQUE_VERS_CAISSE, 1L, new BigDecimal("6000"), null, null)))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Solde insuffisant à la banque Equity Bank");
        verify(comptabilite, never()).enregistrer(any(TransactionCaisse.class), any(), anyString());
    }
}
