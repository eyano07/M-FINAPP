package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.Article;
import com.mbsc.finapp.domain.LigneNoteFrais;
import com.mbsc.finapp.domain.NoteFrais;
import com.mbsc.finapp.domain.User;
import com.mbsc.finapp.domain.enums.RoleType;
import com.mbsc.finapp.domain.enums.TypeArticle;

import java.util.Set;

/**
 * Réimputation des lignes d'une note de frais (02/12/2026).
 *
 * <ul>
 *   <li>Une ligne de dépense ordinaire se réimpute toujours.</li>
 *   <li>Une ligne d'achat de marchandise garde le compte de son article : au paiement, la marchandise entre aussi en stock
 *   par une seconde écriture, si bien qu'une réimputation la compterait deux fois. Sauf pour un consommable non stockable
 *   (605x) : aucune écriture de stock ne suit, son compte se corrige comme une dépense ordinaire.</li>
 *   <li>Même règle pour la ligne de frais d'achat (transport, manutention) : réimputable si la note n'achète que des
 *   consommables non stockables.</li>
 * </ul>
 *
 * <p>Note de la logistique : créée par un compte LOGISTIQUE ou GEST_PATRIMOINE (achats de consommables, de stock...). Le
 * comptable en est prévenu à la soumission et peut en corriger les comptes, comme le DFIN.</p>
 */
public final class ReimputationNote {

    private static final Set<RoleType> ROLES_LOGISTIQUE = Set.of(RoleType.LOGISTIQUE, RoleType.GEST_PATRIMOINE);

    private ReimputationNote() {
    }

    public static boolean reimputable(LigneNoteFrais ligne, NoteFrais note) {
        if (ligne.isAchatMarchandise()) {
            return consommableNonStockable(ligne.getArticle());
        }
        if (ligne.isFraisApproche()) {
            return note != null && note.getLignes().stream().filter(LigneNoteFrais::isAchatMarchandise)
                .allMatch(l -> consommableNonStockable(l.getArticle()));
        }
        return true;
    }

    public static boolean noteLogistique(NoteFrais note) {
        User createur = note == null ? null : note.getCreateur();
        return createur != null && createur.getRoles() != null
            && createur.getRoles().stream().anyMatch(r -> ROLES_LOGISTIQUE.contains(r.getNom()));
    }

    private static boolean consommableNonStockable(Article article) {
        return article != null && article.getType() == TypeArticle.CONSOMMABLE && StockService.suiviHorsComptabilite(article);
    }
}
