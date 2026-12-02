package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.CompteOHADA;
import com.mbsc.finapp.repository.CompteOHADARepository;

import java.util.Optional;

/**
 * Comptes créés à la demande (02/12/2026) : le compte attendu est pris s'il existe, sinon il est créé sous son parent
 * (compte manuel, imputable), comme le fait le comptable dans le plan comptable.
 */
public final class ComptesCreesALaDemande {

    private ComptesCreesALaDemande() { }

    /**
     * Le compte {@code numero} s'il existe (60541...), sinon créé sous {@code parentNumero} avec {@code libelle}.
     * Un compte existant mais désactivé ou non imputable n'est pas recréé : l'erreur le signale.
     */
    public static CompteOHADA parNumero(CompteOHADARepository repo, String numero, String libelle, String parentNumero) {
        Optional<CompteOHADA> existant = repo.findByNumero(numero);
        if (existant.isPresent()) {
            CompteOHADA c = existant.get();
            if (!c.isActif() || !c.isImputable()) {
                throw new IllegalStateException("Le compte " + numero + " « " + c.getLibelle()
                    + " » existe mais est désactivé ou non imputable : réactivez-le dans le plan comptable.");
            }
            return c;
        }
        return creer(repo, numero, libelle, parent(repo, parentNumero));
    }

    /**
     * Le compte de libellé {@code libelle} sous {@code parentNumero} (« Courses de Service » sous 618) s'il existe, sinon
     * créé au premier numéro libre : parent + 1 chiffre (6187), puis parent + 2 chiffres (61810...).
     */
    public static CompteOHADA parLibelle(CompteOHADARepository repo, String parentNumero, String libelle) {
        Optional<CompteOHADA> existant = repo.findByLibelleIgnoreCaseOrderByNumeroAsc(libelle).stream()
            .filter(c -> c.getNumero() != null && c.getNumero().startsWith(parentNumero) && !c.getNumero().equals(parentNumero))
            .filter(c -> c.isActif() && c.isImputable())
            .findFirst();
        if (existant.isPresent()) {
            return existant.get();
        }
        CompteOHADA parent = parent(repo, parentNumero);
        for (int i = 1; i <= 99; i++) {
            String numero = parentNumero + (i <= 9 ? String.valueOf(i) : "%02d".formatted(i));
            if (!repo.existsByNumero(numero)) {
                return creer(repo, numero, libelle, parent);
            }
        }
        throw new IllegalStateException("Plus de numéro libre sous le compte " + parentNumero + " pour « " + libelle + " ».");
    }

    private static CompteOHADA parent(CompteOHADARepository repo, String parentNumero) {
        return repo.findByNumero(parentNumero)
            .orElseThrow(() -> new IllegalStateException("Compte " + parentNumero + " absent du plan comptable"));
    }

    private static CompteOHADA creer(CompteOHADARepository repo, String numero, String libelle, CompteOHADA parent) {
        return repo.save(CompteOHADA.builder()
            .numero(numero)
            .libelle(libelle)
            .type(parent.getType())
            .classe(parent.getClasse())
            .parent(parent)
            .manuel(true)
            .imputable(true)
            .actif(true)
            .build());
    }
}
