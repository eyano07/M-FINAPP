package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.Article;
import com.mbsc.finapp.domain.CompteOHADA;
import com.mbsc.finapp.domain.enums.TypeArticle;
import com.mbsc.finapp.domain.enums.TypeCompte;
import com.mbsc.finapp.dto.logistique.ArticleRequest;
import com.mbsc.finapp.dto.logistique.ArticleResponse;
import com.mbsc.finapp.repository.ArticleRepository;
import com.mbsc.finapp.repository.CompteOHADARepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Sous-comptes ouverts au nom d'une marchandise à sa création (18/12/2026). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ArticleSousComptesTest {

    @Mock ArticleRepository articles;
    @Mock CompteOHADARepository comptes;
    @InjectMocks StockService service;

    private final CompteOHADA ventes = compte("7011", "Ventes de marchandises : dans la Région", TypeCompte.PRODUIT, 7);
    private final CompteOHADA stock = compte("3111", "Marchandises A1", TypeCompte.ACTIF, 3);
    private final CompteOHADA achats = compte("6011", "Achats de marchandises : dans la Région", TypeCompte.CHARGE, 6);
    private final CompteOHADA variation = compte("6031", "Variations des stocks de marchandises", TypeCompte.CHARGE, 6);

    private static CompteOHADA compte(String numero, String libelle, TypeCompte type, int classe) {
        return CompteOHADA.builder().numero(numero).libelle(libelle).type(type).classe(classe).imputable(true).build();
    }

    @BeforeEach
    void plan() {
        for (CompteOHADA c : List.of(ventes, stock, achats, variation)) {
            when(comptes.findByNumero(c.getNumero())).thenReturn(Optional.of(c));
        }
        Set<String> pris = Set.of("70111", "31111", "60111");
        when(comptes.existsByNumero(anyString())).thenAnswer(i -> pris.contains(i.<String>getArgument(0)));
        when(comptes.save(any(CompteOHADA.class))).thenAnswer(i -> i.getArgument(0));
        when(articles.codesCommencantPar(anyString())).thenReturn(List.of("ART-0001"));
        when(articles.save(any(Article.class))).thenAnswer(i -> i.getArgument(0));
    }

    private static ArticleRequest requete(TypeArticle type) {
        return new ArticleRequest(null, "Clavier", "pièce", type, null, null, null, null, null, null, null,
            new BigDecimal("12"), null, false, true, null, true, null);
    }

    @Test
    void uneMarchandiseRecoitSesSousComptesDeVenteStockEtAchat() {
        ArticleResponse r = service.creerArticle(requete(TypeArticle.MARCHANDISE));

        assertThat(r.compteProduitNumero()).isEqualTo("70112");
        assertThat(r.compteStockNumero()).isEqualTo("31112");
        assertThat(r.compteAchatNumero()).isEqualTo("60112");
        assertThat(r.compteChargeNumero()).isEqualTo("6031");
        org.mockito.ArgumentCaptor<CompteOHADA> c = org.mockito.ArgumentCaptor.forClass(CompteOHADA.class);
        verify(comptes, org.mockito.Mockito.times(3)).save(c.capture());
        CompteOHADA vente = c.getAllValues().get(0);
        assertThat(vente.getLibelle()).isEqualTo("Ventes : Clavier");
        assertThat(vente.getParent()).isSameAs(ventes);
        assertThat(vente.getClasse()).isEqualTo(7);
        assertThat(vente.isImputable()).isTrue();
        assertThat(c.getAllValues().get(1).getLibelle()).isEqualTo("Stock : Clavier");
        assertThat(c.getAllValues().get(2).getLibelle()).isEqualTo("Achats : Clavier");
    }

    @Test
    void unServiceNOuvreAucunSousCompte() {
        service.creerArticle(requete(TypeArticle.SERVICE));
        verify(comptes, never()).save(any(CompteOHADA.class));
    }
}
