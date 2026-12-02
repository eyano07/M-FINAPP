package com.mbsc.finapp.service.patrimoine;

import com.mbsc.finapp.domain.CompteOHADA;
import com.mbsc.finapp.repository.ArticleRepository;
import com.mbsc.finapp.repository.CompteOHADARepository;
import com.mbsc.finapp.repository.EntrepotRepository;
import com.mbsc.finapp.security.CurrentUserProvider;
import com.mbsc.finapp.service.ConversionDeviseService;
import com.mbsc.finapp.service.NoteFraisService;
import com.mbsc.finapp.service.StorageService;
import com.mbsc.finapp.service.patrimoine.ConsommableService.TypeConsommable;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Types à compte direct : le compte détaillé s'il existe (60541, 604213, 60511, 60521), sinon le compte du type. */
class ConsommableCompteDirectTest {

    private ConsommableService service(Map<String, CompteOHADA> plan) {
        CompteOHADARepository repo = mock(CompteOHADARepository.class);
        when(repo.findByNumero(anyString())).thenAnswer(i -> Optional.ofNullable(plan.get((String) i.getArgument(0))));
        return new ConsommableService(mock(JdbcTemplate.class), mock(ArticleRepository.class), repo, mock(CurrentUserProvider.class),
            mock(StorageService.class), mock(NoteFraisService.class), mock(EntrepotRepository.class), mock(ConversionDeviseService.class));
    }

    private static CompteOHADA compte(String numero) {
        return CompteOHADA.builder().numero(numero).libelle("Compte " + numero).imputable(true).actif(true).build();
    }

    @Test
    void le_compte_detaille_est_pris_s_il_existe_sinon_celui_du_type() {
        ConsommableService complet = service(Map.of("6054", compte("6054"), "60541", compte("60541"), "6042", compte("6042"),
            "604213", compte("604213"), "6051", compte("6051"), "60511", compte("60511"), "6052", compte("6052"), "60521", compte("60521")));
        assertThat(complet.compteDirect(TypeConsommable.PRODUITS_NETTOYAGE).getNumero()).isEqualTo("60541");
        assertThat(complet.compteDirect(TypeConsommable.MATIERES_COMBUSTIBLES).getNumero()).isEqualTo("604213");
        assertThat(complet.compteDirect(TypeConsommable.EAU).getNumero()).isEqualTo("60511");
        assertThat(complet.compteDirect(TypeConsommable.ELECTRICITE).getNumero()).isEqualTo("60521");

        ConsommableService minimal = service(Map.of("6054", compte("6054"), "6051", compte("6051")));
        assertThat(minimal.compteDirect(TypeConsommable.PRODUITS_NETTOYAGE).getNumero()).isEqualTo("6054");
        assertThat(minimal.compteDirect(TypeConsommable.EAU).getNumero()).isEqualTo("6051");
        assertThat(TypeConsommable.FOURNITURES_BUREAU.compteDirect()).isFalse();
    }
}
