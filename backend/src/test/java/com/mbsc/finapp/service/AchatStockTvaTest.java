package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.Article;
import com.mbsc.finapp.domain.Fournisseur;
import com.mbsc.finapp.domain.enums.Devise;
import com.mbsc.finapp.domain.enums.StatutNote;
import com.mbsc.finapp.domain.enums.TypeArticle;
import com.mbsc.finapp.dto.notes.LigneNoteFraisRequest;
import com.mbsc.finapp.dto.notes.NoteFraisDetailResponse;
import com.mbsc.finapp.dto.notes.NoteFraisRequest;
import com.mbsc.finapp.repository.ArticleRepository;
import com.mbsc.finapp.repository.FournisseurRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Demande d'achat de la logistique : la case TVA de chaque ligne est transmise à la note de frais, qui calcule la TVA
 * due au taux du système. Les frais de transport et manutention restent hors TVA.
 */
class AchatStockTvaTest {

    @Test
    void laCaseTvaDeChaqueLigneEstTransmiseALaNote() {
        NoteFraisService notes = mock(NoteFraisService.class);
        ArticleRepository articles = mock(ArticleRepository.class);
        FournisseurRepository fournisseurs = mock(FournisseurRepository.class);
        AchatStockService service = new AchatStockService(notes, articles, fournisseurs, mock(NotificationService.class));

        when(articles.findById(1L)).thenReturn(Optional.of(article(1L, "Ordinateur I7 HP")));
        when(articles.findById(2L)).thenReturn(Optional.of(article(2L, "Ramette papier")));
        Fournisseur zenith = new Fournisseur();
        zenith.setNom("ZENITH");
        when(fournisseurs.findById(9L)).thenReturn(Optional.of(zenith));
        NoteFraisDetailResponse note = mock(NoteFraisDetailResponse.class);
        when(note.id()).thenReturn(5L);
        when(note.reference()).thenReturn("NF-2026-000005");
        when(note.statut()).thenReturn(StatutNote.SOUMISE);
        when(note.montant()).thenReturn(new BigDecimal("1176.00"));
        when(note.devise()).thenReturn(Devise.USD);
        when(notes.creerEtSoumettreAchatInterne(any(), anyString(), anyString())).thenReturn(note);

        service.demander(new AchatStockService.AchatRequest(9L, Devise.USD, List.of(
            new AchatStockService.LigneAchat(1L, 3L, new BigDecimal("2"), new BigDecimal("500"), true),
            new AchatStockService.LigneAchat(2L, 3L, new BigDecimal("10"), new BigDecimal("5"), false)),
            new BigDecimal("20"), null, null));

        ArgumentCaptor<NoteFraisRequest> requete = ArgumentCaptor.forClass(NoteFraisRequest.class);
        verify(notes).creerEtSoumettreAchatInterne(requete.capture(), anyString(), anyString());
        List<LigneNoteFraisRequest> lignes = requete.getValue().lignes();
        assertThat(lignes).hasSize(3);
        assertThat(lignes.get(0).soumisTva()).isTrue();
        assertThat(lignes.get(1).soumisTva()).isFalse();
        // Transport et manutention : jamais soumis à la TVA.
        assertThat(lignes.get(2).fraisApproche()).isTrue();
        assertThat(lignes.get(2).soumisTva()).isFalse();
    }

    @Test
    void sansCaseLaLigneNEstPasSoumise() {
        NoteFraisService notes = mock(NoteFraisService.class);
        ArticleRepository articles = mock(ArticleRepository.class);
        FournisseurRepository fournisseurs = mock(FournisseurRepository.class);
        AchatStockService service = new AchatStockService(notes, articles, fournisseurs, mock(NotificationService.class));
        when(articles.findById(1L)).thenReturn(Optional.of(article(1L, "Ordinateur I7 HP")));
        Fournisseur f = new Fournisseur();
        f.setNom("ZENITH");
        when(fournisseurs.findById(9L)).thenReturn(Optional.of(f));
        NoteFraisDetailResponse note = mock(NoteFraisDetailResponse.class);
        when(note.statut()).thenReturn(StatutNote.SOUMISE);
        when(note.montant()).thenReturn(BigDecimal.TEN);
        when(note.devise()).thenReturn(Devise.USD);
        when(notes.creerEtSoumettreAchatInterne(any(), anyString(), anyString())).thenReturn(note);

        // Ancien client (pas de champ soumisTva) : null vaut « non soumis ».
        service.demander(new AchatStockService.AchatRequest(9L, Devise.USD, List.of(
            new AchatStockService.LigneAchat(1L, 3L, BigDecimal.ONE, BigDecimal.TEN, null)), null, null, null));

        ArgumentCaptor<NoteFraisRequest> requete = ArgumentCaptor.forClass(NoteFraisRequest.class);
        verify(notes).creerEtSoumettreAchatInterne(requete.capture(), anyString(), anyString());
        assertThat(requete.getValue().lignes().get(0).soumisTva()).isFalse();
    }

    private static Article article(Long id, String libelle) {
        Article a = new Article();
        a.setId(id);
        a.setLibelle(libelle);
        a.setType(TypeArticle.MARCHANDISE);
        a.setActif(true);
        return a;
    }
}
