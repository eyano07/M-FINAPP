package com.mbsc.finapp.service.patrimoine;

import com.mbsc.finapp.domain.CompteOHADA;
import com.mbsc.finapp.domain.enums.TypeCompte;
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

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Eau et électricité : le compte REGIDESO (sous 6051) ou SNEL (sous 6052) par défaut, s'il existe. */
class ConsommableCompteParDefautTest {

    private static CompteOHADA compte(String numero, String libelle, boolean imputable) {
        return CompteOHADA.builder().numero(numero).libelle(libelle).type(TypeCompte.CHARGE).classe(6).imputable(imputable).actif(true).build();
    }

    private ConsommableService service(List<CompteOHADA> comptes) {
        CompteOHADARepository repo = mock(CompteOHADARepository.class);
        when(repo.findAllByOrderByNumeroAsc()).thenReturn(comptes);
        return new ConsommableService(mock(JdbcTemplate.class), mock(ArticleRepository.class), repo, mock(CurrentUserProvider.class),
            mock(StorageService.class), mock(NoteFraisService.class), mock(EntrepotRepository.class), mock(ConversionDeviseService.class));
    }

    private final List<CompteOHADA> plan = List.of(
        compte("6051", "Fournitures non stockables – Eau", false),
        compte("60511", "Eau – bureau", true),
        compte("60512", "REGIDESO", true),
        compte("6052", "Fournitures non stockables – Électricité", false),
        compte("60521", "Facture SNEL", true),
        compte("6055", "Fournitures de bureau", false));

    @Test
    void l_eau_prend_le_compte_regideso_et_l_electricite_le_compte_snel() {
        ConsommableService s = service(plan);
        assertThat(s.compteParDefaut(TypeConsommable.EAU)).map(CompteOHADA::getNumero).contains("60512");
        assertThat(s.compteParDefaut(TypeConsommable.ELECTRICITE)).map(CompteOHADA::getNumero).contains("60521");
    }

    @Test
    void sans_compte_du_fournisseur_ou_pour_les_autres_types_un_sous_compte_est_cree() {
        ConsommableService s = service(List.of(compte("6051", "Eau", false), compte("60511", "Eau – bureau", true)));
        assertThat(s.compteParDefaut(TypeConsommable.EAU)).isEmpty();
        assertThat(service(plan).compteParDefaut(TypeConsommable.FOURNITURES_BUREAU)).isEmpty();
    }
}
