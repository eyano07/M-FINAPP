package com.mbsc.finapp.service.patrimoine;

import com.mbsc.finapp.domain.CompteOHADA;
import com.mbsc.finapp.dto.notes.LigneNoteFraisRequest;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Frais d'achat des consommables : répartis au prorata sur les comptes d'achat (605x) des consommables achetés. */
class ConsommableFraisAchatTest {

    private static CompteOHADA compte(long id, String numero, String libelle) {
        return CompteOHADA.builder().id(id).numero(numero).libelle(libelle).build();
    }

    @Test
    void les_frais_se_repartissent_au_prorata_et_leur_somme_est_exacte() {
        Map<CompteOHADA, BigDecimal> parCompte = new LinkedHashMap<>();
        parCompte.put(compte(1, "605501", "Ancre imprimante"), new BigDecimal("270"));
        parCompte.put(compte(2, "605502", "Papier duplicateur"), new BigDecimal("20"));
        parCompte.put(compte(3, "605401", "Savon"), new BigDecimal("10"));

        List<LigneNoteFraisRequest> lignes = ConsommableService.lignesFraisAchat(new BigDecimal("10"), parCompte);

        assertThat(lignes).extracting(LigneNoteFraisRequest::compteImputation).containsExactly("605501", "605502", "605401");
        assertThat(lignes).extracting(LigneNoteFraisRequest::montant)
            .containsExactly(new BigDecimal("9.00"), new BigDecimal("0.67"), new BigDecimal("0.33"));
        assertThat(lignes).allMatch(l -> !Boolean.TRUE.equals(l.achatMarchandise()));
        assertThat(lignes.stream().map(LigneNoteFraisRequest::montant).reduce(BigDecimal.ZERO, BigDecimal::add))
            .isEqualByComparingTo("10");
    }

    @Test
    void sans_frais_aucune_ligne() {
        Map<CompteOHADA, BigDecimal> parCompte = Map.of(compte(1, "605501", "Ancre"), new BigDecimal("270"));
        assertThat(ConsommableService.lignesFraisAchat(null, parCompte)).isEmpty();
        assertThat(ConsommableService.lignesFraisAchat(BigDecimal.ZERO, parCompte)).isEmpty();
    }
}
