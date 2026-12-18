package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.BulletinPaie;
import com.mbsc.finapp.domain.Employe;
import com.mbsc.finapp.domain.ParametresPaie;
import com.mbsc.finapp.domain.User;
import com.mbsc.finapp.domain.enums.StatutBulletin;
import com.mbsc.finapp.repository.BulletinPaieRepository;
import com.mbsc.finapp.repository.EmployeRepository;
import com.mbsc.finapp.repository.UserRepository;
import com.mbsc.finapp.security.CurrentUserProvider;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * La clôture de la paie par le DFIN verrouille les bulletins sans écrire de pièce, quel que soit l'ancien paramètre
 * de comptabilisation : la paie est comptabilisée au paiement de la note de paie, datée du jour du paiement.
 */
class BulletinPaieComptabilisationTest {

    private final BulletinPaieRepository repository = mock(BulletinPaieRepository.class);
    private final ParametresPaieService parametres = mock(ParametresPaieService.class);
    private final CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
    private final PaieNoteService paieNotes = mock(PaieNoteService.class);
    private final BulletinPaieService service = new BulletinPaieService(repository, mock(EmployeRepository.class),
        mock(UserRepository.class), parametres, mock(PayrollCalculationService.class),
        mock(ConversionDeviseService.class), currentUser, paieNotes, mock(AvanceSalaireService.class),
        mock(DemandeCloturePaieService.class));

    BulletinPaieComptabilisationTest() {
        when(currentUser.requireUser()).thenReturn(new User());
    }

    private static BulletinPaie bulletin() {
        return BulletinPaie.builder()
            .employe(Employe.builder().nomComplet("Agent").matricule("M1").build())
            .mois(9).annee(2026).statut(StatutBulletin.VALIDE)
            .salaireNet(new BigDecimal("500"))
            .build();
    }

    @Test
    void laClotureVerrouilleSansEcrireDePiece() {
        for (boolean ancienModeAutomatique : new boolean[] {true, false}) {
            when(parametres.get()).thenReturn(ParametresPaie.builder().comptabiliserPaie(ancienModeAutomatique).build());
            List<BulletinPaie> bs = List.of(bulletin(), bulletin());
            when(repository.findByPeriode(9, 2026)).thenReturn(bs);

            var clotures = service.cloturerPeriode(9, 2026);

            assertThat(bs).allMatch(b -> b.getDateCloture() != null && b.getPieceComptable() == null);
            assertThat(clotures).allMatch(r -> r.cloture() && r.pieceReference() == null);
        }
        verifyNoInteractions(paieNotes);
    }
}
