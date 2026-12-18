package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.NoteFrais;
import com.mbsc.finapp.domain.ParametresPaie;
import com.mbsc.finapp.domain.enums.CategorieNote;
import com.mbsc.finapp.domain.enums.OrganismePaie;
import com.mbsc.finapp.domain.enums.StatutNote;
import com.mbsc.finapp.dto.drh.NotesPaieResponse;
import com.mbsc.finapp.dto.drh.NotesPaieResponse.NoteResume;
import com.mbsc.finapp.dto.drh.NotesPaieResponse.VersementFiscal;
import com.mbsc.finapp.service.CotisationsEtatService.Panneau;
import com.mbsc.finapp.service.CotisationsEtatService.StatutPeriode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Panneaux des cotisations à l'État : reste à payer, dettes en retard (échéance le 15 du mois suivant), dernier mois.
 */
class CotisationsEtatServiceTest {

    private static final LocalDate AUJOURDHUI = LocalDate.of(2026, 12, 18);

    @Test
    void moisPayeEnRetardEtAEcheanceSontDistingues() {
        List<NotesPaieResponse> etats = List.of(
            // Décembre listé en premier : le panneau trie lui-même les mois.
            mois(12, 2026, OrganismePaie.IPR, "300", null),
            mois(10, 2026, OrganismePaie.IPR, "250", note(StatutNote.PAYEE, "250")),
            mois(11, 2026, OrganismePaie.IPR, "280", note(StatutNote.VALIDEE_DA, "280")));

        Panneau p = CotisationsEtatService.calculer(OrganismePaie.IPR, "IPR", etats, AUJOURDHUI);

        // Octobre payé ; novembre (échéance 15/12, dépassée) en retard bien que sa note soit en circuit ;
        // décembre (échéance 15/01/2027) à payer, pas encore en retard.
        assertThat(p.resteAPayer()).isEqualByComparingTo("580");
        assertThat(p.montantEnRetard()).isEqualByComparingTo("280");
        assertThat(p.moisEnRetard()).isEqualTo(1);
        assertThat(p.impayes()).extracting(CotisationsEtatService.Periode::mois).containsExactly(11, 12);
        assertThat(p.impayes().get(0).statut()).isEqualTo(StatutPeriode.EN_PAIEMENT);
        assertThat(p.dernierePeriode().mois()).isEqualTo(12);
        assertThat(p.dernierePeriode().statut()).isEqualTo(StatutPeriode.A_PAYER);
        assertThat(p.dernierePeriode().enRetard()).isFalse();
        assertThat(p.dernierePeriode().echeance()).isEqualTo(LocalDate.of(2027, 1, 15));
    }

    @Test
    void chaqueOrganismeNeLitQueSonPropreVersement() {
        NotesPaieResponse nov = new NotesPaieResponse(11, 2026, 3, 0, true, 3, new BigDecimal("900"),
            note(StatutNote.PAYEE, "900"), true, List.of(
                versement(OrganismePaie.IPR, "120", note(StatutNote.PAYEE, "120")),
                versement(OrganismePaie.CNSS, "210", null),
                versement(OrganismePaie.INPP, "45", null)),
            List.of(), true);

        Panneau ipr = CotisationsEtatService.calculer(OrganismePaie.IPR, "IPR", List.of(nov), AUJOURDHUI);
        Panneau cnss = CotisationsEtatService.calculer(OrganismePaie.CNSS, "INSS (CNSS)", List.of(nov), AUJOURDHUI);
        Panneau inpp = CotisationsEtatService.calculer(OrganismePaie.INPP, "INPP", List.of(nov), AUJOURDHUI);

        assertThat(ipr.resteAPayer()).isZero();
        assertThat(ipr.dernierePeriode().statut()).isEqualTo(StatutPeriode.PAYE);
        assertThat(cnss.montantEnRetard()).isEqualByComparingTo("210");
        assertThat(inpp.montantEnRetard()).isEqualByComparingTo("45");
        assertThat(cnss.organisme()).startsWith("CNSS");
    }

    @Test
    void unMoisComptabiliseAvantLesNotesDePaieNEstPasUneDette() {
        // Aucune note de paie et aucun bulletin éligible : réglé hors de l'application.
        NotesPaieResponse historique = new NotesPaieResponse(3, 2026, 4, 0, true, 0, BigDecimal.ZERO,
            null, false, List.of(versement(OrganismePaie.INPP, "60", null)), List.of(), true);

        Panneau p = CotisationsEtatService.calculer(OrganismePaie.INPP, "INPP", List.of(historique), AUJOURDHUI);

        assertThat(p.resteAPayer()).isZero();
        assertThat(p.dernierePeriode()).isNull();
        assertThat(p.impayes()).isEmpty();
    }

    @Test
    void sansPaieLePanneauEstVide() {
        Panneau p = CotisationsEtatService.calculer(OrganismePaie.IPR, "IPR", List.of(), AUJOURDHUI);
        assertThat(p.resteAPayer()).isZero();
        assertThat(p.moisEnRetard()).isZero();
        assertThat(p.dernierePeriode()).isNull();
    }

    @Test
    void lEcheanceEstLe15DuMoisSuivant() {
        assertThat(CotisationsEtatService.echeance(1, 2026)).isEqualTo(LocalDate.of(2026, 2, 15));
        assertThat(CotisationsEtatService.echeance(12, 2026)).isEqualTo(LocalDate.of(2027, 1, 15));
    }

    // ---------------------------------------------------------------------
    // Mode « Fiscalité fixe »
    // ---------------------------------------------------------------------

    @Test
    void enModeFixeChaqueMoisDuVautLeMontantFixeSaufNoteDejaCreee() {
        Map<YearMonth, List<NoteFrais>> notes = new LinkedHashMap<>();
        notes.put(YearMonth.of(2026, 10), List.of(noteVersement(OrganismePaie.IPR, StatutNote.PAYEE, "500")));
        // Novembre : la note IPR a été annulée, celle de l'INPP ne concerne pas l'IPR.
        notes.put(YearMonth.of(2026, 11), List.of(noteVersement(OrganismePaie.IPR, StatutNote.ANNULEE, "500"),
            noteVersement(OrganismePaie.INPP, StatutNote.SOUMISE, "80")));
        // Décembre : note créée quand le montant fixe était de 450, elle garde son montant.
        notes.put(YearMonth.of(2026, 12), List.of(noteVersement(OrganismePaie.IPR, StatutNote.VERIFIEE_DFIN, "450")));

        Panneau p = CotisationsEtatService.calculerFixe(OrganismePaie.IPR, "IPR", new BigDecimal("500"), notes, AUJOURDHUI);

        assertThat(p.montantFixe()).isTrue();
        assertThat(p.montantMensuel()).isEqualByComparingTo("500");
        assertThat(p.impayes()).extracting(CotisationsEtatService.Periode::mois).containsExactly(11, 12);
        assertThat(p.impayes().get(0).statut()).isEqualTo(StatutPeriode.A_PAYER);
        assertThat(p.impayes().get(0).noteId()).isNull();
        assertThat(p.impayes().get(1).statut()).isEqualTo(StatutPeriode.EN_PAIEMENT);
        assertThat(p.impayes().get(1).noteId()).isEqualTo(7L);
        assertThat(p.resteAPayer()).isEqualByComparingTo("950");
        // Novembre : échéance le 15/12, dépassée le 18/12.
        assertThat(p.montantEnRetard()).isEqualByComparingTo("500");
        assertThat(p.moisEnRetard()).isEqualTo(1);
    }

    /** 18/12/2026 : l'ONEM a son panneau, réglé sur son compte 44281, et ne compte que ses propres notes. */
    @Test
    void lOnemASonPanneauEtSonCompte() {
        assertThat(CotisationsEtatService.ORGANISMES).containsExactly(OrganismePaie.IPR, OrganismePaie.CNSS,
            OrganismePaie.INPP, OrganismePaie.ONEM);
        assertThat(CotisationsEtatService.ventilationFixe(OrganismePaie.ONEM, new BigDecimal("25"), null))
            .containsExactly(java.util.Map.entry("44281", new BigDecimal("25")));
        Map<YearMonth, List<NoteFrais>> notes = new LinkedHashMap<>();
        notes.put(YearMonth.of(2026, 12), List.of(noteVersement(OrganismePaie.INPP, StatutNote.PAYEE, "80")));
        Panneau p = CotisationsEtatService.calculerFixe(OrganismePaie.ONEM, "ONEM", new BigDecimal("25"), notes, AUJOURDHUI);
        assertThat(p.code()).isEqualTo("ONEM");
        assertThat(p.resteAPayer()).isEqualByComparingTo("25");
        assertThat(CotisationsEtatService.titre(OrganismePaie.ONEM)).isEqualTo("ONEM");
    }

    @Test
    void lesMoisDusVontDuMoisDeDepartAuMoisEnCours() {
        assertThat(CotisationsEtatService.moisDus(LocalDate.of(2026, 10, 1), AUJOURDHUI))
            .containsExactly(YearMonth.of(2026, 10), YearMonth.of(2026, 11), YearMonth.of(2026, 12));
        assertThat(CotisationsEtatService.moisDus(LocalDate.of(2027, 1, 1), AUJOURDHUI)).isEmpty();
        assertThat(CotisationsEtatService.moisDus(null, AUJOURDHUI)).isEmpty();
        assertThat(CotisationsEtatService.moisDus(LocalDate.of(1990, 1, 1), AUJOURDHUI))
            .hasSize(CotisationsEtatService.MOIS_MAX);
    }

    @Test
    void laNoteFixeCnssEstRepartieParBrancheAuProrataDesTaux() {
        ParametresPaie taux = new ParametresPaie();
        taux.setTauxCnssOuvriere(new BigDecimal("0.05"));
        taux.setTauxCnssPensionPatronale(new BigDecimal("0.05"));
        taux.setTauxCnssPf(new BigDecimal("0.065"));
        taux.setTauxCnssRp(new BigDecimal("0.015"));

        Map<String, BigDecimal> v = CotisationsEtatService.ventilationFixe(OrganismePaie.CNSS, new BigDecimal("1000.00"), taux);

        // 18 % au total : prestations familiales 6,5/18, risques professionnels 1,5/18, retraite 10/18 (et l'arrondi).
        assertThat(v).containsOnlyKeys("4311", "4312", "4313");
        assertThat(v.get("4311")).isEqualByComparingTo("361.11");
        assertThat(v.get("4312")).isEqualByComparingTo("83.33");
        assertThat(v.get("4313")).isEqualByComparingTo("555.56");
        assertThat(v.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add)).isEqualByComparingTo("1000.00");
        assertThat(CotisationsEtatService.ventilationFixe(OrganismePaie.IPR, new BigDecimal("300"), taux))
            .containsOnlyKeys("4472");
        assertThat(CotisationsEtatService.ventilationFixe(OrganismePaie.INPP, new BigDecimal("40"), taux))
            .containsOnlyKeys("44282");
    }

    private static NoteFrais noteVersement(OrganismePaie o, StatutNote statut, String montant) {
        NoteFrais n = new NoteFrais();
        n.setId(7L);
        n.setReference("NF-2026-000200");
        n.setCategorie(CategorieNote.IMPOT_PAIE);
        n.setOrganismePaie(o);
        n.setStatut(statut);
        n.setMontant(new BigDecimal(montant));
        return n;
    }

    private static NotesPaieResponse mois(int mois, int annee, OrganismePaie o, String montant, NoteResume note) {
        return new NotesPaieResponse(mois, annee, 2, 0, true, 2, new BigDecimal("1000"), null, false,
            List.of(versement(o, montant, note)), List.of(), false);
    }

    private static VersementFiscal versement(OrganismePaie o, String montant, NoteResume note) {
        return new VersementFiscal(o, o.libelle(), o.beneficiaire(), o.compte(), o.comptes(), new BigDecimal(montant), note);
    }

    private static NoteResume note(StatutNote statut, String montant) {
        return new NoteResume(1L, "NF-2026-000100", statut, new BigDecimal(montant), "USD", null);
    }
}
