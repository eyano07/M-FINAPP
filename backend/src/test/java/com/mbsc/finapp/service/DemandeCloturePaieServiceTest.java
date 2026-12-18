package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.BulletinPaie;
import com.mbsc.finapp.domain.User;
import com.mbsc.finapp.domain.enums.RoleType;
import com.mbsc.finapp.domain.enums.StatutBulletin;
import com.mbsc.finapp.domain.enums.TypeNotification;
import com.mbsc.finapp.exception.TransitionInvalideException;
import com.mbsc.finapp.repository.BulletinPaieRepository;
import com.mbsc.finapp.security.CurrentUserProvider;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Demande de clôture de la paie par le DRH (18/12/2026) : conditions, verrou des bulletins, rejet par le DFIN. */
class DemandeCloturePaieServiceTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final BulletinPaieRepository bulletins = mock(BulletinPaieRepository.class);
    private final NotificationService notifications = mock(NotificationService.class);
    private final CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
    private final DemandeCloturePaieService service = new DemandeCloturePaieService(jdbc, bulletins, notifications, currentUser);

    private static BulletinPaie bulletin(StatutBulletin statut, boolean cloture) {
        BulletinPaie b = new BulletinPaie();
        b.setStatut(statut);
        b.setMois(12);
        b.setAnnee(2026);
        if (cloture) b.setDateCloture(Instant.now());
        return b;
    }

    @SuppressWarnings("unchecked")
    private void etatEnBase(DemandeCloturePaieService.Statut statut) {
        List<DemandeCloturePaieService.Demande> lignes = statut == null ? List.of()
            : List.of(new DemandeCloturePaieService.Demande(12, 2026, statut, "Annie K", null, null, null, null));
        when(jdbc.query(anyString(), any(RowMapper.class), eq(12), eq(2026))).thenReturn(lignes);
    }

    @Test
    void uneDemandeExigeDesBulletinsValidesSansBrouillon() {
        assertThatThrownBy(() -> DemandeCloturePaieService.verifierDemandable(
            List.of(bulletin(StatutBulletin.VALIDE, false), bulletin(StatutBulletin.BROUILLON, false)), 12, 2026))
            .isInstanceOf(TransitionInvalideException.class).hasMessageContaining("brouillon");
        assertThatThrownBy(() -> DemandeCloturePaieService.verifierDemandable(List.of(), 12, 2026))
            .hasMessageContaining("Aucun bulletin validé");
        assertThatThrownBy(() -> DemandeCloturePaieService.verifierDemandable(
            List.of(bulletin(StatutBulletin.VALIDE, true)), 12, 2026)).hasMessageContaining("déjà clôturée");
        assertThatCode(() -> DemandeCloturePaieService.verifierDemandable(
            List.of(bulletin(StatutBulletin.VALIDE, false), bulletin(StatutBulletin.ANNULE, false)), 12, 2026))
            .doesNotThrowAnyException();
    }

    @Test
    void laDemandeNotifieLeDfin() {
        etatEnBase(null);
        when(bulletins.findByPeriode(12, 2026)).thenReturn(List.of(bulletin(StatutBulletin.VALIDE, false)));
        User drh = new User();
        drh.setPrenom("Annie");
        drh.setNom("K");
        when(currentUser.requireUser()).thenReturn(drh);

        service.demander(12, 2026);

        verify(notifications).notifierRole(eq(RoleType.DFIN), eq(TypeNotification.PAIE_CLOTURE_DEMANDEE), anyString(),
            contains("décembre 2026"), eq("/drh/bulletins?mois=12&annee=2026"), isNull());
    }

    @Test
    void uneDemandeEnAttenteVerrouilleLesBulletins() {
        etatEnBase(DemandeCloturePaieService.Statut.EN_ATTENTE);
        assertThatThrownBy(() -> service.exigerPeriodeModifiable(12, 2026))
            .isInstanceOf(TransitionInvalideException.class).hasMessageContaining("demandée au DFIN");
        assertThatThrownBy(() -> service.demander(12, 2026)).hasMessageContaining("déjà demandée");
    }

    @Test
    void apresUnRejetLeDrhPeutCorriger() {
        etatEnBase(DemandeCloturePaieService.Statut.REJETEE);
        assertThatCode(() -> service.exigerPeriodeModifiable(12, 2026)).doesNotThrowAnyException();
        etatEnBase(null);
        assertThatCode(() -> service.exigerPeriodeModifiable(12, 2026)).doesNotThrowAnyException();
    }

    @Test
    void leRejetExigeUnMotifEtUneDemandeEnAttente() {
        etatEnBase(DemandeCloturePaieService.Statut.EN_ATTENTE);
        assertThatThrownBy(() -> service.rejeter(12, 2026, " ")).hasMessageContaining("motif");
        when(currentUser.requireUser()).thenReturn(new User());

        service.rejeter(12, 2026, "Prime de Claude à revoir");

        verify(notifications).notifierRole(eq(RoleType.RESP_DRH), eq(TypeNotification.PAIE_CLOTURE_REJETEE), anyString(),
            contains("Prime de Claude à revoir"), anyString(), isNull());

        etatEnBase(DemandeCloturePaieService.Statut.ACCEPTEE);
        assertThatThrownBy(() -> service.rejeter(12, 2026, "trop tard")).hasMessageContaining("Aucune demande");
        verify(notifications, never()).notifierRole(eq(RoleType.DFIN), any(), anyString(), anyString(), anyString(), any());
    }
}
