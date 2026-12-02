package com.mbsc.finapp.service.patrimoine;

import com.mbsc.finapp.dto.notes.LigneNoteFraisRequest;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/** Frais d'achat des consommables : une seule ligne de frais d'approche, comme pour les achats du restaurant. */
class ConsommableFraisAchatTest {

    @Test
    void les_frais_font_une_seule_ligne_de_frais_d_approche() {
        LigneNoteFraisRequest l = ConsommableService.ligneFraisAchat(new BigDecimal("10")).orElseThrow();
        assertThat(l.fraisApproche()).isTrue();
        assertThat(l.achatMarchandise()).isFalse();
        assertThat(l.montant()).isEqualByComparingTo("10.00");
        assertThat(l.compteImputation()).isNull();   // fixé par NoteFraisService#imputerFraisApproche
    }

    @Test
    void sans_frais_aucune_ligne() {
        assertThat(ConsommableService.ligneFraisAchat(null)).isEmpty();
        assertThat(ConsommableService.ligneFraisAchat(BigDecimal.ZERO)).isEmpty();
    }
}
