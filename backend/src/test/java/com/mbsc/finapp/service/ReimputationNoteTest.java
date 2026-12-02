package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.Article;
import com.mbsc.finapp.domain.CompteOHADA;
import com.mbsc.finapp.domain.LigneNoteFrais;
import com.mbsc.finapp.domain.NoteFrais;
import com.mbsc.finapp.domain.Role;
import com.mbsc.finapp.domain.User;
import com.mbsc.finapp.domain.enums.RoleType;
import com.mbsc.finapp.domain.enums.TypeArticle;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Lignes réimputables (consommables non stockables compris) et notes de la logistique. */
class ReimputationNoteTest {

    private static Article article(TypeArticle type, boolean compteStock) {
        Article a = new Article();
        a.setType(type);
        a.setCompteStock(compteStock ? CompteOHADA.builder().numero("3111").build() : null);
        return a;
    }

    private static NoteFrais note(RoleType role, LigneNoteFrais... lignes) {
        User u = User.builder().id(1L).roles(new HashSet<>(Set.of(Role.builder().nom(role).build()))).build();
        NoteFrais n = NoteFrais.builder().createur(u).montant(BigDecimal.ZERO).build();
        for (LigneNoteFrais l : lignes) n.addLigne(l);
        return n;
    }

    @Test
    void un_achat_de_consommable_et_ses_frais_se_reimputent_pas_une_marchandise_stockee() {
        LigneNoteFrais consommable = LigneNoteFrais.builder().achatMarchandise(true).article(article(TypeArticle.CONSOMMABLE, false))
            .montant(BigDecimal.TEN).build();
        LigneNoteFrais frais = LigneNoteFrais.builder().fraisApproche(true).montant(BigDecimal.ONE).build();
        NoteFrais n = note(RoleType.LOGISTIQUE, consommable, frais);
        assertThat(ReimputationNote.reimputable(consommable, n)).isTrue();
        assertThat(ReimputationNote.reimputable(frais, n)).isTrue();

        LigneNoteFrais boisson = LigneNoteFrais.builder().achatMarchandise(true).article(article(TypeArticle.BOISSON, true))
            .montant(BigDecimal.TEN).build();
        LigneNoteFrais fraisBoisson = LigneNoteFrais.builder().fraisApproche(true).montant(BigDecimal.ONE).build();
        NoteFrais bar = note(RoleType.RESP_BAR, boisson, fraisBoisson);
        assertThat(ReimputationNote.reimputable(boisson, bar)).isFalse();
        assertThat(ReimputationNote.reimputable(fraisBoisson, bar)).isFalse();
    }

    @Test
    void une_note_de_la_logistique_est_reconnue_par_son_createur() {
        assertThat(ReimputationNote.noteLogistique(note(RoleType.LOGISTIQUE))).isTrue();
        assertThat(ReimputationNote.noteLogistique(note(RoleType.GEST_PATRIMOINE))).isTrue();
        assertThat(ReimputationNote.noteLogistique(note(RoleType.COMPTABLE))).isFalse();
    }
}
