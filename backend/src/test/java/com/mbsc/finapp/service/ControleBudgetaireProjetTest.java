package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.Budget;
import com.mbsc.finapp.domain.CompteOHADA;
import com.mbsc.finapp.domain.LigneBudget;
import com.mbsc.finapp.domain.LigneNoteFrais;
import com.mbsc.finapp.domain.NoteFrais;
import com.mbsc.finapp.domain.enums.Devise;
import com.mbsc.finapp.domain.enums.DureeBudget;
import com.mbsc.finapp.domain.enums.ModuleMetier;
import com.mbsc.finapp.domain.enums.SensTransaction;
import com.mbsc.finapp.domain.enums.StatutBudget;
import com.mbsc.finapp.domain.enums.StatutControleBudget;
import com.mbsc.finapp.domain.enums.TypeBudget;
import com.mbsc.finapp.domain.enums.TypeCompte;
import com.mbsc.finapp.dto.budget.ControleBudgetaireResponse;
import com.mbsc.finapp.dto.budget.ControleBudgetaireResponse.LigneControle;
import com.mbsc.finapp.repository.BudgetRepository;
import com.mbsc.finapp.repository.CompteOHADARepository;
import com.mbsc.finapp.repository.EcritureGrandLivreRepository;
import com.mbsc.finapp.repository.NoteFraisRepository;
import com.mbsc.finapp.repository.ServiceBudgetaireRepository;
import com.mbsc.finapp.service.projet.ExecutionStockProjet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Contrôle d'une note payée sur le budget d'un projet (exécution par le stock des projets, V169) : la note ne doit pas
 * se gêner elle-même. Payée, elle est déjà dans l'exécution (biens en attente dans le stock commun = engagé, biens
 * affectés au projet = réalisé) ; comparer encore son montant au disponible la signalait à tort en dépassement.
 */
class ControleBudgetaireProjetTest {

    private static final Instant DECEMBRE = Instant.parse("2026-12-03T10:00:00Z");
    private static final String SEMOULE = "65880101";
    private static final String HARICOT = "65880102";

    private ControleBudgetaireService controle;
    private ExecutionStockProjet stock;
    private Budget budgetProjet;

    private static CompteOHADA compte(String numero, String libelle) {
        return CompteOHADA.builder().numero(numero).libelle(libelle).type(TypeCompte.CHARGE).classe(6).build();
    }

    private static LigneBudget ligne(long id, CompteOHADA compte, String montant) {
        Map<Integer, BigDecimal> m = new TreeMap<>();
        for (int i = 1; i <= 12; i++) m.put(i, BigDecimal.ZERO);
        m.put(12, new BigDecimal(montant));
        return LigneBudget.builder().id(id).compte(compte).mois(m).montantPrevu(new BigDecimal(montant)).build();
    }

    private static BigDecimal[] decembre(String montant) {
        BigDecimal[] serie = MoteurBudgetaire.zeros();
        serie[11] = new BigDecimal(montant);
        return serie;
    }

    @BeforeEach
    void preparer() {
        Map<String, CompteOHADA> plan = new HashMap<>();
        plan.put(SEMOULE, compte(SEMOULE, "Projet — Semoule 25kg"));
        plan.put(HARICOT, compte(HARICOT, "Projet — Haricot"));

        // Budget du projet Kasompo, décembre : semoule 83,64 ; haricot 68,10.
        budgetProjet = Budget.builder().id(14L).reference("BUD-2026-000001").intitule("Projet Kasompo").exercice(2026)
            .duree(DureeBudget.MENSUEL).periode(12).statut(StatutBudget.EN_EXECUTION).typeBudget(TypeBudget.SECONDAIRE).build();
        budgetProjet.addLigne(ligne(1, plan.get(SEMOULE), "83.64"));
        budgetProjet.addLigne(ligne(2, plan.get(HARICOT), "68.10"));

        BudgetRepository budgets = mock(BudgetRepository.class);
        when(budgets.findByExerciceAndStatut(2026, StatutBudget.EN_EXECUTION)).thenReturn(List.of(budgetProjet));
        CompteOHADARepository comptes = mock(CompteOHADARepository.class);
        when(comptes.findByNumero(anyString())).thenAnswer(i -> Optional.ofNullable(plan.get((String) i.getArgument(0))));
        EcritureGrandLivreRepository ecritures = mock(EcritureGrandLivreRepository.class);
        when(ecritures.mouvementsMensuelsBudgetaires(any(), any())).thenReturn(List.of());
        NoteFraisRepository notes = mock(NoteFraisRepository.class);
        when(notes.findDecaissementsAvecLignes(any(), any(), any())).thenReturn(List.of());

        // La note NF-2026-000002 a payé 4 sacs de semoule (83,64) et 20 pots de haricot (45,40). Semoule : 2 sacs affectés
        // au projet (réalisé 41,82), 2 en attente dans le stock commun (engagé 41,82). Haricot : 10 pots affectés (22,70),
        // 10 revenus au stock commun (22,70).
        stock = mock(ExecutionStockProjet.class);
        when(stock.pour(14L, 2026)).thenReturn(new ExecutionStockProjet.Execution(
            Map.of(SEMOULE, decembre("41.82"), HARICOT, decembre("22.70")),
            Map.of(SEMOULE, decembre("41.82"), HARICOT, decembre("22.70"))));
        when(stock.achatsDeLaNote(7L)).thenReturn(Map.of(SEMOULE, new BigDecimal("83.64"), HARICOT, new BigDecimal("45.40")));

        SuiviBudgetaireService suivi = new SuiviBudgetaireService(ecritures, notes, comptes, mock(ConversionDeviseService.class),
            mock(ServiceBudgetaireRepository.class));
        ReflectionTestUtils.setField(suivi, "stockProjets", stock);
        ModuleConfigService modules = mock(ModuleConfigService.class);
        when(modules.estActif(ModuleMetier.BUDGET)).thenReturn(true);
        controle = new ControleBudgetaireService(budgets, comptes, suivi, mock(ConversionDeviseService.class), modules,
            mock(ServiceBudgetaireRepository.class));
        ReflectionTestUtils.setField(controle, "stockProjets", stock);
    }

    private NoteFrais note(long id, String... compteEtMontant) {
        NoteFrais n = NoteFrais.builder().id(id).reference("NF-2026-00000" + id).objet("Achats projet").beneficiaire("Shekinah")
            .montant(BigDecimal.ZERO).devise(Devise.USD).sens(SensTransaction.DECAISSEMENT).dateCreation(DECEMBRE)
            .budgetSecondaire(budgetProjet).build();
        for (int i = 0; i < compteEtMontant.length; i += 2) {
            n.addLigne(LigneNoteFrais.builder().compteImputation(compte(compteEtMontant[i], "Projet"))
                .montant(new BigDecimal(compteEtMontant[i + 1])).build());
        }
        return n;
    }

    @Test
    void la_note_payee_ne_se_compte_pas_contre_elle_meme() {
        ControleBudgetaireResponse r = controle.controlerNote(note(7, SEMOULE, "83.64", HARICOT, "45.40"));

        assertThat(r.statut()).isEqualTo(StatutControleBudget.CONFORME);
        LigneControle semoule = r.lignes().get(0);
        assertThat(semoule.statut()).isEqualTo(StatutControleBudget.CONFORME);
        assertThat(semoule.disponibleCumule()).isEqualByComparingTo("83.64");
        assertThat(semoule.engage()).isEqualByComparingTo("0");
        assertThat(semoule.realiseCumule()).isEqualByComparingTo("0");
        LigneControle haricot = r.lignes().get(1);
        assertThat(haricot.statut()).isEqualTo(StatutControleBudget.CONFORME);
        assertThat(haricot.disponibleCumule()).isEqualByComparingTo("68.10");
    }

    @Test
    void une_autre_note_voit_le_stock_deja_consomme() {
        ControleBudgetaireResponse r = controle.controlerNote(note(8, SEMOULE, "10", HARICOT, "30"));

        assertThat(r.lignes()).extracting(LigneControle::statut)
            .containsExactly(StatutControleBudget.DEPASSEMENT, StatutControleBudget.DEPASSEMENT);
        assertThat(r.lignes().get(0).disponibleCumule()).isEqualByComparingTo("0");
        assertThat(r.lignes().get(1).disponibleCumule()).isEqualByComparingTo("22.70");
    }

    @Test
    void la_part_retiree_ne_descend_jamais_sous_zero() {
        // Une partie des biens de la note a été affectée à un autre projet : elle n'est plus dans l'exécution de celui-ci.
        when(stock.pour(14L, 2026)).thenReturn(new ExecutionStockProjet.Execution(
            Map.of(SEMOULE, decembre("20.91")), Map.of()));

        LigneControle semoule = controle.controlerNote(note(7, SEMOULE, "83.64")).lignes().get(0);

        assertThat(semoule.engage()).isEqualByComparingTo("0");
        assertThat(semoule.realiseCumule()).isEqualByComparingTo("0");
        assertThat(semoule.disponibleCumule()).isEqualByComparingTo("83.64");
        assertThat(semoule.statut()).isEqualTo(StatutControleBudget.CONFORME);
    }
}
