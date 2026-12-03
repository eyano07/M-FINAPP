package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.CompteOHADA;
import com.mbsc.finapp.domain.EtablissementTresorerie;
import com.mbsc.finapp.domain.TransactionBancaire;
import com.mbsc.finapp.domain.TransactionCaisse;
import com.mbsc.finapp.domain.User;
import com.mbsc.finapp.domain.enums.RoleType;
import com.mbsc.finapp.domain.enums.SensTransaction;
import com.mbsc.finapp.domain.enums.TypeEtablissement;
import com.mbsc.finapp.domain.enums.TypeNotification;
import com.mbsc.finapp.repository.EcritureGrandLivreRepository;
import com.mbsc.finapp.security.CurrentUserProvider;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Virement interne entre une banque et la caisse (03/12/2026), saisi par le caissier, par le compte 585 « Virements de
 * fonds » (SYSCOHADA), qui se solde aussitôt :
 * <ul>
 *   <li>banque -> caisse (retrait par chèque) : opération bancaire D 585 / C 52xx, puis opération de caisse D 571 / C 585 ;</li>
 *   <li>caisse -> banque (versement) : opération de caisse D 585 / C 571, puis opération bancaire D 52xx / C 585.</li>
 * </ul>
 * Les deux opérations apparaissent dans l'historique de la caisse et de la banque, chacune avec sa pièce (journaux CAISSE
 * et BANQUE). Le compte qui donne l'argent doit avoir le solde suffisant. Le DFIN, le comptable et le DA sont prévenus.
 */
@Service
@RequiredArgsConstructor
public class VirementInterneService {

    private static final Logger log = LoggerFactory.getLogger(VirementInterneService.class);

    public static final String COMPTE_VIREMENTS = "585";

    public enum SensVirement { BANQUE_VERS_CAISSE, CAISSE_VERS_BANQUE }

    /** {@code reference} : numéro du chèque (retrait) ou du bordereau de versement, facultatif. */
    public record VirementRequest(@NotNull SensVirement sens, @NotNull Long etablissementId,
                                  @NotNull @DecimalMin(value = "0.01", message = "Le montant doit être positif") BigDecimal montant,
                                  @Size(max = 60) String reference, @Size(max = 150) String libelle) { }

    public record VirementResponse(String sens, BigDecimal montant, String banque, String libelleCaisse, String libelleBanque,
                                   String transactionCaisse, String recuCaisse, String transactionBanque) { }

    private final EcritureComptableService comptabilite;
    private final EtablissementTresorerieService etablissements;
    private final EcritureGrandLivreRepository ecritureRepository;
    private final ReferenceGenerator referenceGenerator;
    private final ConversionDeviseService conversionDevise;
    private final CurrentUserProvider currentUser;
    private final NotificationService notifications;

    @PreAuthorize("hasRole('CAISSIER')")
    @Transactional
    public VirementResponse virer(VirementRequest r) {
        User caissier = currentUser.requireUser();
        EtablissementTresorerie banque = etablissements.requireEtablissement(r.etablissementId(), TypeEtablissement.BANQUE);
        if (!banque.isActif()) {
            throw new IllegalArgumentException("La banque " + banque.getNom() + " est désactivée.");
        }
        CompteOHADA virements = comptabilite.compteParNumero(COMPTE_VIREMENTS);
        BigDecimal montant = r.montant().setScale(2, RoundingMode.HALF_UP);
        boolean versCaisse = r.sens() == SensVirement.BANQUE_VERS_CAISSE;

        // Le compte qui donne l'argent doit le contenir (devise de base du grand livre).
        String source = versCaisse ? banque.getCompte().getNumero() : EcritureComptableService.COMPTE_CAISSE;
        BigDecimal solde = ecritureRepository.soldePourCompte(source);
        if (solde == null) solde = BigDecimal.ZERO;
        if (montant.compareTo(solde) > 0) {
            throw new IllegalArgumentException("Solde insuffisant " + (versCaisse ? "à la banque " + banque.getNom() : "en caisse")
                + " : " + solde.setScale(2, RoundingMode.HALF_UP).toPlainString() + " " + ConversionDeviseService.DEVISE_BASE
                + " disponibles, " + montant.toPlainString() + " demandés.");
        }

        String ref = StringUtils.hasText(r.reference()) ? r.reference().trim() : null;
        String precision = StringUtils.hasText(r.libelle()) ? " — " + r.libelle().trim() : "";
        String libBanque;
        String libCaisse;
        if (versCaisse) {
            libBanque = "Retrait fond" + (ref == null ? "" : " — chèque N° " + ref) + precision + " (" + banque.getNom() + ")";
            libCaisse = "Appro. caisse" + (ref == null ? "" : " — chèque N° " + ref) + precision + " (" + banque.getNom() + ")";
        } else {
            libCaisse = "Versement en banque" + (ref == null ? "" : " — bordereau N° " + ref) + precision + " (" + banque.getNom() + ")";
            libBanque = "Versement de la caisse" + (ref == null ? "" : " — bordereau N° " + ref) + precision + " (" + banque.getNom() + ")";
        }
        BigDecimal taux = conversionDevise.tauxCourant();
        Instant maintenant = Instant.now();

        TransactionBancaire tb = TransactionBancaire.builder()
            .uuid(UUID.randomUUID())
            .reference(referenceGenerator.pourTransactionBancaire())
            .montant(montant)
            .sens(versCaisse ? SensTransaction.DECAISSEMENT : SensTransaction.ENCAISSEMENT)
            .libelle(libBanque)
            .operateur(caissier)
            .etablissement(banque)
            .numeroRecu(referenceGenerator.pourRecuBanque())
            .dateOperation(maintenant)
            .tauxJournalier(taux)
            .build();
        TransactionCaisse tc = TransactionCaisse.builder()
            .uuid(UUID.randomUUID())
            .reference(referenceGenerator.pourTransaction())
            .montant(montant)
            .sens(versCaisse ? SensTransaction.ENCAISSEMENT : SensTransaction.DECAISSEMENT)
            .libelle(libCaisse)
            .caissier(caissier)
            .numeroRecu(referenceGenerator.pourRecu())
            .dateOperation(maintenant)
            .tauxJournalier(taux)
            .build();

        // L'argent sort d'abord du compte qui le donne (585 au débit), puis entre dans l'autre (585 au crédit).
        TransactionBancaire banqueEnregistree;
        TransactionCaisse caisseEnregistree;
        if (versCaisse) {
            banqueEnregistree = comptabilite.enregistrerBancaire(tb, banque.getCompte(), virements, libBanque, null);
            caisseEnregistree = comptabilite.enregistrer(tc, virements, libCaisse);
        } else {
            caisseEnregistree = comptabilite.enregistrer(tc, virements, libCaisse);
            banqueEnregistree = comptabilite.enregistrerBancaire(tb, banque.getCompte(), virements, libBanque, null);
        }
        log.info("Virement interne {} de {} [banque={}, caisse={}, par={}]", r.sens(), montant,
            banqueEnregistree.getReference(), caisseEnregistree.getReference(), caissier.getEmail());

        String message = libCaisse + " : " + montant.toPlainString() + " "
            + ConversionDeviseService.DEVISE_BASE + " (opérations " + caisseEnregistree.getReference() + " et "
            + banqueEnregistree.getReference() + ").";
        for (RoleType role : List.of(RoleType.DFIN, RoleType.COMPTABLE, RoleType.DA)) {
            notifications.notifierRole(role, TypeNotification.ENCAISSEMENT_CAISSE,
                versCaisse ? "Approvisionnement de la caisse" : "Versement en banque", message, "/caisse", null);
        }
        return new VirementResponse(r.sens().name(), montant, banque.getNom(), libCaisse, libBanque,
            caisseEnregistree.getReference(), caisseEnregistree.getNumeroRecu(), banqueEnregistree.getReference());
    }
}
