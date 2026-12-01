package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.Budget;
import com.mbsc.finapp.domain.CompteOHADA;
import com.mbsc.finapp.domain.Role;
import com.mbsc.finapp.domain.User;
import com.mbsc.finapp.domain.enums.DureeBudget;
import com.mbsc.finapp.domain.enums.ModuleMetier;
import com.mbsc.finapp.domain.enums.RoleType;
import com.mbsc.finapp.domain.enums.StatutBudget;
import com.mbsc.finapp.domain.enums.TypeBudget;
import com.mbsc.finapp.domain.enums.TypeCompte;
import com.mbsc.finapp.dto.notes.ActionWorkflowRequest;
import com.mbsc.finapp.exception.TransitionInvalideException;
import com.mbsc.finapp.repository.BudgetRepository;
import com.mbsc.finapp.repository.CompteOHADARepository;
import com.mbsc.finapp.repository.ServiceBudgetaireRepository;
import com.mbsc.finapp.security.CurrentUserProvider;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Corrections de l'audit du 01/12/2026 sur le circuit des budgets et le rattachement des notes aux budgets de projet. */
class AuditBudgetCorrectionsTest {

    private static final LocalDate DECEMBRE = LocalDate.of(2026, 12, 15);
    private static final String COMPTE_PROJET = "65880101";

    // --- Circuit du budget -----------------------------------------------------------------------------------------

    private final BudgetRepository budgets = mock(BudgetRepository.class);
    private final CurrentUserProvider courant = mock(CurrentUserProvider.class);
    private final BudgetService service = new BudgetService(budgets, mock(CompteOHADARepository.class), mock(ReferenceGenerator.class),
        courant, mock(SuiviBudgetaireService.class), mock(ServiceBudgetaireRepository.class), mock(NotificationService.class),
        mock(BudgetSoumissions.class));

    private static User agent(long id, String prenom, String nom, RoleType role) {
        return User.builder().id(id).prenom(prenom).nom(nom).email(prenom.toLowerCase() + "@mbsc.cd").actif(true)
            .roles(new HashSet<>(Set.of(Role.builder().nom(role).build()))).build();
    }

    private final User dfin = agent(7L, "Bruno", "Kalunga", RoleType.DFIN);
    private final User da = agent(8L, "Ray", "Kalala", RoleType.DA);

    private Budget budget(StatutBudget statut) {
        Budget b = Budget.builder().id(10L).reference("BUD-2026-000010").intitule("Décembre").exercice(2026)
            .duree(DureeBudget.MENSUEL).periode(12).statut(statut).elaborePar(dfin).build();
        b.addLigne(BudgetParServiceTest.ligne(101, "6011", TypeCompte.CHARGE, null, 12, "1500"));
        when(budgets.findWithLignesById(10L)).thenReturn(Optional.of(b));
        return b;
    }

    @Test
    void un_rejet_ne_remplit_pas_approuve_par_et_nomme_son_auteur() {
        when(courant.requireUser()).thenReturn(da);
        Budget b = budget(StatutBudget.SOUMIS);

        service.rejeter(10L, new ActionWorkflowRequest("Montants trop élevés"));

        assertThat(b.getApprouvePar()).isNull();
        assertThat(b.getMotifRejet()).isEqualTo("Montants trop élevés (rejeté par Ray Kalala, DA)");

        when(courant.requireUser()).thenReturn(dfin);
        Budget aVerifier = budget(StatutBudget.A_VERIFIER_DFIN);
        service.rejeter(10L, new ActionWorkflowRequest("Comptes à revoir"));
        assertThat(aVerifier.getApprouvePar()).isNull();
        assertThat(aVerifier.getMotifRejet()).endsWith("(rejeté par Bruno Kalunga, DFIN, à la vérification)");
    }

    @Test
    void une_revision_qui_attend_le_dfin_empeche_d_en_ouvrir_une_autre() {
        when(courant.requireUser()).thenReturn(dfin);
        budget(StatutBudget.EN_EXECUTION);
        Budget enVerification = Budget.builder().id(11L).statut(StatutBudget.A_VERIFIER_DFIN).build();
        when(budgets.findByRevisionDe_Id(10L)).thenReturn(List.of(enVerification));

        assertThatThrownBy(() -> service.reviser(10L)).isInstanceOf(TransitionInvalideException.class)
            .hasMessageContaining("déjà en cours");
    }

    @Test
    void supprimer_le_budget_d_un_projet_le_rend_a_budgeter_avant_la_suppression() {
        when(courant.requireUser()).thenReturn(dfin);
        Budget b = budget(StatutBudget.REJETE);

        service.supprimer(10L);

        InOrder ordre = inOrder(budgets);
        ordre.verify(budgets).detacherDesProjets(10L);
        ordre.verify(budgets).delete(b);
    }

    // --- Budget d'une note déduit de ses comptes -----------------------------------------------------------------

    private ControleBudgetaireService controleAvecProjet() {
        Budget principal = BudgetParServiceTest.budgetDecembre();   // 6011, 6042, 6052, 7011
        Budget projet = Budget.builder().id(20L).reference("BUD-2026-000020").intitule("Projet Puits").exercice(2026)
            .duree(DureeBudget.MENSUEL).periode(12).statut(StatutBudget.EN_EXECUTION).typeBudget(TypeBudget.SECONDAIRE).build();
        projet.addLigne(BudgetParServiceTest.ligne(201, COMPTE_PROJET, TypeCompte.CHARGE, null, 12, "900"));
        projet.addLigne(BudgetParServiceTest.ligne(202, "6011", TypeCompte.CHARGE, null, 12, "100"));
        BudgetRepository repo = mock(BudgetRepository.class);
        when(repo.findByExerciceAndStatut(2026, StatutBudget.EN_EXECUTION)).thenReturn(List.of(principal, projet));
        CompteOHADARepository comptes = mock(CompteOHADARepository.class);
        when(comptes.findByNumero(anyString())).thenAnswer(i -> {
            String n = i.getArgument(0);
            CompteOHADA c = BudgetParServiceTest.compte(n, TypeCompte.CHARGE);
            if (n.equals(COMPTE_PROJET)) c.setLibelle("Projet — Ciment");
            return Optional.of(c);
        });
        ModuleConfigService modules = mock(ModuleConfigService.class);
        when(modules.estActif(ModuleMetier.BUDGET)).thenReturn(true);
        return new ControleBudgetaireService(repo, comptes, mock(SuiviBudgetaireService.class), mock(ConversionDeviseService.class),
            modules, mock(ServiceBudgetaireRepository.class));
    }

    @Test
    void un_compte_de_projet_va_au_budget_du_projet() {
        assertThat(controleAvecProjet().budgetSecondaireDeduit(List.of(COMPTE_PROJET), DECEMBRE))
            .map(Budget::getReference).contains("BUD-2026-000020");
    }

    @Test
    void un_compte_courant_deja_prevu_par_le_budget_principal_y_reste() {
        // Avant l'audit : le 6011 du budget du projet attirait toutes les notes sur 6011.
        assertThat(controleAvecProjet().budgetSecondaireDeduit(List.of("6011"), DECEMBRE)).isEmpty();
    }

    @Test
    void une_note_mixte_que_le_budget_du_projet_ne_couvre_pas_entierement_reste_au_principal() {
        // Avant l'audit : la note entière basculait sur le budget du projet et sa ligne 6052 devenait hors budget.
        assertThat(controleAvecProjet().budgetSecondaireDeduit(List.of(COMPTE_PROJET, "6052"), DECEMBRE)).isEmpty();
    }
}
