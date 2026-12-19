package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.BulletinPaie;
import com.mbsc.finapp.domain.enums.StatutBulletin;
import com.mbsc.finapp.domain.enums.StatutNote;
import com.mbsc.finapp.exception.RessourceIntrouvableException;
import com.mbsc.finapp.repository.BulletinPaieRepository;
import com.mbsc.finapp.repository.EmployeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Historique de paie d'un agent pour sa fiche détaillée (19/12/2026) : ses bulletins, et combien de fois il a été
 * payé. Un bulletin est payé quand la note de paie qui le règle est PAYÉE ; la date du paiement est celle de la pièce
 * de paie, écrite au paiement par le caissier.
 */
@Service
@RequiredArgsConstructor
public class EmployeFicheService {

    private final EmployeRepository employes;
    private final BulletinPaieRepository bulletins;

    public record LignePaie(Long bulletinId, int mois, int annee, StatutBulletin statut, BigDecimal salaireNet,
                            BigDecimal netFc, String notePaie, boolean payee, LocalDate datePaiement) {}

    public record HistoriquePaie(int nombrePaiements, BigDecimal totalPaye, List<LignePaie> bulletins) {}

    @PreAuthorize("hasAnyRole('RESP_DRH', 'ADMIN')")
    @Transactional(readOnly = true)
    public HistoriquePaie historique(Long employeId) {
        if (!employes.existsById(employeId)) {
            throw RessourceIntrouvableException.of("Employe", employeId);
        }
        List<LignePaie> lignes = bulletins.findByEmploye(employeId).stream()
            .filter(b -> b.getStatut() != StatutBulletin.ANNULE)
            .map(EmployeFicheService::ligne)
            .toList();
        List<LignePaie> payees = lignes.stream().filter(LignePaie::payee).toList();
        BigDecimal total = payees.stream().map(LignePaie::salaireNet)
            .map(v -> v == null ? BigDecimal.ZERO : v).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new HistoriquePaie(payees.size(), total, lignes);
    }

    static LignePaie ligne(BulletinPaie b) {
        boolean payee = b.getNoteFraisPaie() != null && b.getNoteFraisPaie().getStatut() == StatutNote.PAYEE;
        LocalDate date = payee && b.getPieceComptable() != null ? b.getPieceComptable().getDatePiece() : null;
        return new LignePaie(b.getId(), b.getMois(), b.getAnnee(), b.getStatut(), b.getSalaireNet(), b.getNetFc(),
            b.getNoteFraisPaie() != null ? b.getNoteFraisPaie().getReference() : null, payee, date);
    }
}
