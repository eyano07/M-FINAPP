package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.BulletinPaie;
import com.mbsc.finapp.domain.User;
import com.mbsc.finapp.domain.enums.RoleType;
import com.mbsc.finapp.domain.enums.StatutBulletin;
import com.mbsc.finapp.domain.enums.TypeNotification;
import com.mbsc.finapp.exception.TransitionInvalideException;
import com.mbsc.finapp.repository.BulletinPaieRepository;
import com.mbsc.finapp.security.CurrentUserProvider;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * Demande de clôture de la paie d'un mois (18/12/2026). Le DRH, ses bulletins terminés et validés, demande au DFIN de
 * clôturer le mois : le DFIN est notifié et, tant que la demande est en attente, plus aucun bulletin du mois ne peut
 * être créé, modifié, validé, repassé en brouillon, annulé ni supprimé. Le DFIN clôture le mois (la demande est alors
 * acceptée et le DRH prévenu) ou rejette la demande en motivant : le DRH peut de nouveau corriger ses bulletins, puis
 * redemander la clôture.
 */
@Service
@RequiredArgsConstructor
public class DemandeCloturePaieService {

    private static final Logger log = LoggerFactory.getLogger(DemandeCloturePaieService.class);

    public enum Statut { EN_ATTENTE, REJETEE, ACCEPTEE }

    /** État de la demande d'un mois ; {@code statut} nul : aucune demande. */
    public record Demande(Integer mois, Integer annee, Statut statut, String demandePar, OffsetDateTime demandeLe,
                          String motifRejet, String traitePar, OffsetDateTime traiteLe) { }

    public record RejetRequest(@NotBlank(message = "Le motif du rejet est obligatoire.") @Size(max = 500) String motif) { }

    private static final String SELECT = """
        select d.mois, d.annee, d.statut, d.demande_le, d.motif_rejet, d.traite_le,
               trim(coalesce(ud.prenom, '') || ' ' || coalesce(ud.nom, '')) as demande_par,
               trim(coalesce(ut.prenom, '') || ' ' || coalesce(ut.nom, '')) as traite_par
          from drh_demandes_cloture_paie d
          left join users ud on ud.id = d.demande_par_id
          left join users ut on ut.id = d.traite_par_id
         where d.mois = ? and d.annee = ?""";

    private static final RowMapper<Demande> LIGNE = (rs, i) -> new Demande(rs.getInt("mois"), rs.getInt("annee"),
        Statut.valueOf(rs.getString("statut")), vide(rs.getString("demande_par")),
        rs.getObject("demande_le", OffsetDateTime.class), rs.getString("motif_rejet"), vide(rs.getString("traite_par")),
        rs.getObject("traite_le", OffsetDateTime.class));

    private final JdbcTemplate jdbc;
    private final BulletinPaieRepository bulletins;
    private final NotificationService notifications;
    private final CurrentUserProvider currentUser;

    @PreAuthorize("hasAnyRole('RESP_DRH', 'DFIN', 'ADMIN')")
    @Transactional(readOnly = true)
    public Demande etat(Integer mois, Integer annee) {
        return lire(mois, annee);
    }

    /** Le DRH demande la clôture : tous les bulletins du mois sont validés (aucun brouillon), le mois n'est pas clos. */
    @PreAuthorize("hasRole('RESP_DRH')")
    @Transactional
    public Demande demander(Integer mois, Integer annee) {
        periodeValide(mois, annee);
        if (lire(mois, annee).statut() == Statut.EN_ATTENTE) {
            throw new TransitionInvalideException("La clôture de " + periode(mois, annee) + " est déjà demandée au DFIN.");
        }
        verifierDemandable(bulletins.findByPeriode(mois, annee), mois, annee);
        User drh = currentUser.requireUser();
        jdbc.update("""
            insert into drh_demandes_cloture_paie (mois, annee, statut, demande_par_id, demande_le)
            values (?, ?, 'EN_ATTENTE', ?, now())
            on conflict (mois, annee) do update set statut = 'EN_ATTENTE', demande_par_id = excluded.demande_par_id,
              demande_le = now(), motif_rejet = null, traite_par_id = null, traite_le = null""",
            mois, annee, drh.getId());
        notifications.notifierRole(RoleType.DFIN, TypeNotification.PAIE_CLOTURE_DEMANDEE,
            "Clôture de la paie demandée",
            nom(drh) + " a terminé les bulletins de " + periode(mois, annee) + " et demande la clôture de la paie.",
            lien(mois, annee), null);
        log.info("Clôture de la paie demandée [periode={}, par={}]", periode(mois, annee), drh.getEmail());
        return lire(mois, annee);
    }

    /** Le DFIN rejette la demande en motivant : le DRH peut de nouveau corriger ses bulletins. */
    @PreAuthorize("hasRole('DFIN')")
    @Transactional
    public Demande rejeter(Integer mois, Integer annee, String motif) {
        if (motif == null || motif.isBlank()) {
            throw new TransitionInvalideException("Le motif du rejet est obligatoire.");
        }
        if (lire(mois, annee).statut() != Statut.EN_ATTENTE) {
            throw new TransitionInvalideException("Aucune demande de clôture en attente pour " + periode(mois, annee) + ".");
        }
        User dfin = currentUser.requireUser();
        jdbc.update("""
            update drh_demandes_cloture_paie set statut = 'REJETEE', motif_rejet = ?, traite_par_id = ?, traite_le = now()
             where mois = ? and annee = ?""", motif.trim(), dfin.getId(), mois, annee);
        notifications.notifierRole(RoleType.RESP_DRH, TypeNotification.PAIE_CLOTURE_REJETEE,
            "Clôture de la paie rejetée",
            "Le DFIN a rejeté la clôture de " + periode(mois, annee) + " : " + motif.trim()
                + ". Corrigez les bulletins, puis redemandez la clôture.",
            lien(mois, annee), null);
        log.info("Demande de clôture de la paie rejetée [periode={}, par={}]", periode(mois, annee), dfin.getEmail());
        return lire(mois, annee);
    }

    /** Appelé à la clôture du mois par le DFIN : la demande en attente est acceptée et le DRH prévenu. */
    @Transactional
    public void apresCloture(Integer mois, Integer annee, User dfin) {
        int n = jdbc.update("""
            update drh_demandes_cloture_paie set statut = 'ACCEPTEE', traite_par_id = ?, traite_le = now()
             where mois = ? and annee = ? and statut = 'EN_ATTENTE'""", dfin == null ? null : dfin.getId(), mois, annee);
        notifications.notifierRole(RoleType.RESP_DRH, TypeNotification.PAIE_CLOTUREE, "Paie clôturée",
            "Le DFIN a clôturé la paie de " + periode(mois, annee) + " : vous pouvez créer la note de paie.",
            lien(mois, annee), null);
        if (n > 0) log.info("Demande de clôture de la paie acceptée [periode={}]", periode(mois, annee));
    }

    /**
     * Verrou du DRH : refuse toute création ou modification d'un bulletin du mois tant que sa clôture est demandée.
     */
    @Transactional(readOnly = true)
    public void exigerPeriodeModifiable(Integer mois, Integer annee) {
        if (mois != null && annee != null && lire(mois, annee).statut() == Statut.EN_ATTENTE) {
            throw new TransitionInvalideException("La clôture de la paie de " + periode(mois, annee) + " est demandée "
                + "au DFIN : les bulletins du mois ne peuvent plus être créés ni modifiés. Le DFIN peut rejeter la "
                + "demande pour vous permettre de les corriger.");
        }
    }

    /** Conditions d'une demande : au moins un bulletin validé non clôturé, aucun brouillon. */
    static void verifierDemandable(List<BulletinPaie> bs, Integer mois, Integer annee) {
        long brouillons = bs.stream().filter(b -> b.getStatut() == StatutBulletin.BROUILLON).count();
        if (brouillons > 0) {
            throw new TransitionInvalideException(brouillons + " bulletin(s) de " + periode(mois, annee)
                + " sont encore en brouillon : validez-les ou annulez-les avant de demander la clôture.");
        }
        long aCloturer = bs.stream().filter(b -> b.getStatut() == StatutBulletin.VALIDE && b.getDateCloture() == null).count();
        if (aCloturer == 0) {
            throw new TransitionInvalideException(bs.stream().anyMatch(b -> b.getDateCloture() != null)
                ? "La paie de " + periode(mois, annee) + " est déjà clôturée."
                : "Aucun bulletin validé pour " + periode(mois, annee) + " : rien à clôturer.");
        }
    }

    private Demande lire(Integer mois, Integer annee) {
        return jdbc.query(SELECT, LIGNE, mois, annee).stream().findFirst()
            .orElse(new Demande(mois, annee, null, null, null, null, null, null));
    }

    private static void periodeValide(Integer mois, Integer annee) {
        if (mois == null || annee == null || mois < 1 || mois > 12) {
            throw new TransitionInvalideException("Période invalide.");
        }
    }

    private static final String[] MOIS = {"janvier", "février", "mars", "avril", "mai", "juin", "juillet", "août",
        "septembre", "octobre", "novembre", "décembre"};

    static String periode(Integer mois, Integer annee) {
        return mois != null && mois >= 1 && mois <= 12 ? MOIS[mois - 1] + " " + annee : mois + "/" + annee;
    }

    private static String lien(Integer mois, Integer annee) {
        return "/drh/bulletins?mois=" + mois + "&annee=" + annee;
    }

    private static String nom(User u) {
        String n = ((u.getPrenom() == null ? "" : u.getPrenom()) + " " + (u.getNom() == null ? "" : u.getNom())).trim();
        return n.isEmpty() ? "Le DRH" : n;
    }

    private static String vide(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
