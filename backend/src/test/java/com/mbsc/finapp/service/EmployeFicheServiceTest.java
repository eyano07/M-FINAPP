package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.BulletinPaie;
import com.mbsc.finapp.domain.NoteFrais;
import com.mbsc.finapp.domain.PieceComptable;
import com.mbsc.finapp.domain.enums.StatutBulletin;
import com.mbsc.finapp.domain.enums.StatutNote;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** Un bulletin compte comme un paiement seulement quand sa note de paie est PAYÉE (19/12/2026). */
class EmployeFicheServiceTest {

    private static BulletinPaie bulletin(StatutNote statutNote) {
        BulletinPaie b = BulletinPaie.builder().mois(11).annee(2026).statut(StatutBulletin.VALIDE)
            .salaireNet(new BigDecimal("893.34")).build();
        if (statutNote != null) {
            NoteFrais n = NoteFrais.builder().reference("NF-2026-000010").statut(statutNote).build();
            b.setNoteFraisPaie(n);
            b.setPieceComptable(PieceComptable.builder().datePiece(LocalDate.of(2026, 12, 19)).build());
        }
        return b;
    }

    @Test
    void bulletinDontLaNoteEstPayeeEstUnPaiementDateDuJourDuPaiement() {
        var l = EmployeFicheService.ligne(bulletin(StatutNote.PAYEE));
        assertThat(l.payee()).isTrue();
        assertThat(l.datePaiement()).isEqualTo(LocalDate.of(2026, 12, 19));
        assertThat(l.notePaie()).isEqualTo("NF-2026-000010");
    }

    @Test
    void bulletinSansNoteOuNoteNonPayeeNestPasUnPaiement() {
        assertThat(EmployeFicheService.ligne(bulletin(null)).payee()).isFalse();
        var l = EmployeFicheService.ligne(bulletin(StatutNote.VALIDEE_DA));
        assertThat(l.payee()).isFalse();
        assertThat(l.datePaiement()).isNull();
    }
}
