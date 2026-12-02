package com.mbsc.finapp.service.patrimoine;

import com.mbsc.finapp.domain.CompteOHADA;
import com.mbsc.finapp.repository.ArticleRepository;
import com.mbsc.finapp.repository.CompteOHADARepository;
import com.mbsc.finapp.repository.EntrepotRepository;
import com.mbsc.finapp.security.CurrentUserProvider;
import com.mbsc.finapp.service.ComptesCreesALaDemande;
import com.mbsc.finapp.service.ConversionDeviseService;
import com.mbsc.finapp.service.NoteFraisService;
import com.mbsc.finapp.service.StorageService;
import com.mbsc.finapp.service.patrimoine.ConsommableService.TypeConsommable;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Types à compte direct : le compte détaillé s'il existe, sinon créé ; « Courses de Service » sous 618 créé au premier numéro libre. */
class ConsommableCompteDirectTest {

    private Map<String, CompteOHADA> plan;
    private CompteOHADARepository repo;

    private ConsommableService service(Map<String, CompteOHADA> initial) {
        plan = new HashMap<>(initial);
        repo = mock(CompteOHADARepository.class);
        when(repo.findByNumero(anyString())).thenAnswer(i -> Optional.ofNullable(plan.get((String) i.getArgument(0))));
        when(repo.existsByNumero(anyString())).thenAnswer(i -> plan.containsKey((String) i.getArgument(0)));
        when(repo.findByLibelleIgnoreCaseOrderByNumeroAsc(anyString())).thenAnswer(i -> plan.values().stream()
            .filter(c -> c.getLibelle().equalsIgnoreCase(i.getArgument(0))).sorted(java.util.Comparator.comparing(CompteOHADA::getNumero)).toList());
        when(repo.save(any(CompteOHADA.class))).thenAnswer(i -> { CompteOHADA c = i.getArgument(0); plan.put(c.getNumero(), c); return c; });
        return new ConsommableService(mock(JdbcTemplate.class), mock(ArticleRepository.class), repo, mock(CurrentUserProvider.class),
            mock(StorageService.class), mock(NoteFraisService.class), mock(EntrepotRepository.class), mock(ConversionDeviseService.class));
    }

    private static CompteOHADA compte(String numero, String libelle, boolean imputable) {
        return CompteOHADA.builder().numero(numero).libelle(libelle).imputable(imputable).actif(true).build();
    }

    private static CompteOHADA compte(String numero) {
        return compte(numero, "Compte " + numero, true);
    }

    @Test
    void le_compte_detaille_est_pris_s_il_existe() {
        ConsommableService complet = service(Map.of("6054", compte("6054"), "60541", compte("60541"), "6042", compte("6042"),
            "604213", compte("604213"), "6051", compte("6051"), "60511", compte("60511"), "6052", compte("6052"), "60521", compte("60521")));
        assertThat(complet.compteDirect(TypeConsommable.PRODUITS_NETTOYAGE).getNumero()).isEqualTo("60541");
        assertThat(complet.compteDirect(TypeConsommable.MATIERES_COMBUSTIBLES).getNumero()).isEqualTo("604213");
        assertThat(complet.compteDirect(TypeConsommable.EAU).getNumero()).isEqualTo("60511");
        assertThat(complet.compteDirect(TypeConsommable.ELECTRICITE).getNumero()).isEqualTo("60521");
        verify(repo, never()).save(any());
        assertThat(TypeConsommable.FOURNITURES_BUREAU.compteDirect()).isFalse();
    }

    @Test
    void le_compte_detaille_absent_est_cree_sous_le_compte_du_type() {
        ConsommableService minimal = service(Map.of("6054", compte("6054"), "6042", compte("6042"), "6051", compte("6051"),
            "6052", compte("6052")));
        CompteOHADA nettoyage = minimal.compteDirect(TypeConsommable.PRODUITS_NETTOYAGE);
        assertThat(nettoyage.getNumero()).isEqualTo("60541");
        assertThat(nettoyage.getLibelle()).isEqualTo("Produits de nettoyage");
        assertThat(nettoyage.getParent().getNumero()).isEqualTo("6054");
        assertThat(nettoyage.isImputable()).isTrue();
        assertThat(minimal.compteDirect(TypeConsommable.MATIERES_COMBUSTIBLES).getLibelle()).isEqualTo("Carburant GROUPE Electro");
        assertThat(minimal.compteDirect(TypeConsommable.EAU).getNumero()).isEqualTo("60511");
        CompteOHADA snel = minimal.compteDirect(TypeConsommable.ELECTRICITE);
        assertThat(snel.getNumero()).isEqualTo("60521");
        assertThat(snel.getLibelle()).isEqualTo("Facture SNEL");
        // Deuxième appel : le compte créé est réutilisé.
        assertThat(minimal.compteDirect(TypeConsommable.ELECTRICITE)).isSameAs(snel);
    }

    @Test
    void courses_de_service_est_cree_sous_618_au_premier_numero_libre_puis_reutilise() {
        service(Map.of("618", compte("618", "Autres frais de transport", false), "6181", compte("6181"), "6184",
            compte("6184", "Péage routier", true), "6182", compte("6182"), "6183", compte("6183"), "6185", compte("6185"),
            "6186", compte("6186")));
        CompteOHADA courses = ComptesCreesALaDemande.parLibelle(repo, "618", "Courses de Service");
        assertThat(courses.getNumero()).isEqualTo("6187");
        assertThat(courses.getParent().getNumero()).isEqualTo("618");
        assertThat(ComptesCreesALaDemande.parLibelle(repo, "618", "courses de service")).isSameAs(courses);
    }
}
