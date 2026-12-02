package com.mbsc.finapp.config;

import com.mbsc.finapp.domain.CompteOHADA;
import com.mbsc.finapp.repository.CompteOHADARepository;
import com.mbsc.finapp.service.ComptesCreesALaDemande;
import com.mbsc.finapp.service.NoteFraisService;
import com.mbsc.finapp.service.instance.InstanceService;
import com.mbsc.finapp.service.patrimoine.ConsommableService.TypeConsommable;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.function.Supplier;

/**
 * Comptes des consommables (02/12/2026), créés automatiquement à chaque démarrage (première utilisation ou après une
 * mise à jour) s'ils n'existent pas encore :
 * <ul>
 *   <li>les comptes détaillés des types à compte direct : 60541 « Produits de nettoyage », 604213 « Carburant GROUPE
 *   Electro », 60511 « Eau », 60521 « Facture SNEL » ;</li>
 *   <li>« Courses de Service » sous 618 (frais d'achat des consommables), au premier numéro libre.</li>
 * </ul>
 * Un compte existant est laissé tel quel. Ne bloque jamais le démarrage : une erreur est journalisée.
 */
@Component
@RequiredArgsConstructor
public class ComptesConsommablesAuDemarrage implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ComptesConsommablesAuDemarrage.class);

    private final CompteOHADARepository compteRepository;
    private final PlatformTransactionManager transactionManager;
    private final InstanceService instance;

    @Override
    public void run(ApplicationArguments args) {
        // Copie en ligne : rien n'est écrit ici, les données viennent du serveur principal.
        if (instance.lectureSeule()) {
            return;
        }
        for (TypeConsommable type : TypeConsommable.values()) {
            if (type.compteDirect()) {
                assurer(type.compteAchat, () -> ComptesCreesALaDemande.parNumero(compteRepository, type.compteDetaille,
                    type.libelleDetaille, type.compteAchat));
            }
        }
        assurer(NoteFraisService.COMPTE_FRAIS_CONSOMMABLES_PARENT, () -> ComptesCreesALaDemande.parLibelle(compteRepository,
            NoteFraisService.COMPTE_FRAIS_CONSOMMABLES_PARENT, NoteFraisService.LIBELLE_FRAIS_CONSOMMABLES));
    }

    private void assurer(String parentNumero, Supplier<CompteOHADA> creation) {
        try {
            new TransactionTemplate(transactionManager).executeWithoutResult(s -> {
                if (!compteRepository.existsByNumero(parentNumero)) {
                    log.warn("Comptes des consommables : compte parent {} absent du plan comptable, rien n'est créé.", parentNumero);
                    return;
                }
                CompteOHADA c = creation.get();
                log.info("Comptes des consommables : {} « {} » disponible.", c.getNumero(), c.getLibelle());
            });
        } catch (RuntimeException e) {
            log.error("Comptes des consommables : {}", e.getMessage());
        }
    }
}
