package com.mbsc.finapp.service;

import com.mbsc.finapp.domain.CompteOHADA;
import com.mbsc.finapp.exception.RessourceIntrouvableException;
import com.mbsc.finapp.repository.CompteOHADARepository;
import com.mbsc.finapp.security.CurrentUserProvider;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * Charges préconfigurées des notes de frais (18/12/2026, V181) : le DFIN (ou l'administrateur) nomme les charges
 * courantes et les relie à un compte de charge — au besoin un sous-compte dédié, créé ici sous le compte choisi
 * (« Carburant groupe électrogène » sous 6042). Le comptable choisit ensuite la charge par son nom dans la note de frais :
 * son compte d'imputation est rempli sans qu'il ait à le connaître.
 */
@Service
@RequiredArgsConstructor
public class ChargePredefinieService {

    static final String GESTION = "hasAnyRole('DFIN', 'ADMIN')";

    public record Charge(Long id, String libelle, String compteNumero, String compteLibelle, String description,
                         boolean actif, String creePar, OffsetDateTime creeLe) { }

    /**
     * {@code compteNumero} : le compte de charge choisi. {@code sousCompte} vrai : un sous-compte dédié, au libellé de la
     * charge, est créé sous ce compte (ou repris s'il existe déjà) ; faux : la charge s'impute sur ce compte même.
     */
    public record ChargeRequest(@NotBlank @Size(max = 150) String libelle, @NotBlank String compteNumero,
                                boolean sousCompte, @Size(max = 500) String description, Boolean actif) { }

    private static final RowMapper<Charge> LIGNE = (rs, i) -> new Charge(rs.getLong("id"), rs.getString("libelle"),
        rs.getString("numero"), rs.getString("compte_libelle"), rs.getString("description"), rs.getBoolean("actif"),
        rs.getString("cree_par"), rs.getObject("cree_le", OffsetDateTime.class));

    private static final String SELECT = """
        select ch.*, c.numero, c.libelle as compte_libelle
        from charges_predefinies ch join comptes_ohada c on c.id = ch.compte_id
        """;

    private final JdbcTemplate jdbc;
    private final CompteOHADARepository comptes;
    private final CurrentUserProvider currentUser;

    /** Charges actives, par ordre alphabétique : celles que propose la note de frais. */
    @Transactional(readOnly = true)
    public List<Charge> actives() {
        return jdbc.query(SELECT + " where ch.actif and c.actif order by lower(ch.libelle)", LIGNE);
    }

    /** Toutes les charges, désactivées comprises (écran de configuration). */
    @PreAuthorize(GESTION)
    @Transactional(readOnly = true)
    public List<Charge> toutes() {
        return jdbc.query(SELECT + " order by ch.actif desc, lower(ch.libelle)", LIGNE);
    }

    @PreAuthorize(GESTION)
    @Transactional
    public Charge creer(ChargeRequest r) {
        String libelle = r.libelle().trim();
        exigerLibelleLibre(libelle, null);
        CompteOHADA compte = compteDe(r, libelle);
        Long id = jdbc.queryForObject("""
            insert into charges_predefinies (libelle, compte_id, description, actif, cree_par) values (?, ?, ?, ?, ?) returning id
            """, Long.class, libelle, compte.getId(), vide(r.description()), r.actif() == null || r.actif(),
            currentUser.requireUser().getEmail());
        return une(id);
    }

    @PreAuthorize(GESTION)
    @Transactional
    public Charge modifier(Long id, ChargeRequest r) {
        une(id);
        String libelle = r.libelle().trim();
        exigerLibelleLibre(libelle, id);
        CompteOHADA compte = compteDe(r, libelle);
        jdbc.update("update charges_predefinies set libelle = ?, compte_id = ?, description = ?, actif = ?, maj_le = now() where id = ?",
            libelle, compte.getId(), vide(r.description()), r.actif() == null || r.actif(), id);
        return une(id);
    }

    /** Retire la charge de la liste. Les notes déjà saisies gardent leur compte : rien d'autre ne change. */
    @PreAuthorize(GESTION)
    @Transactional
    public void supprimer(Long id) {
        une(id);
        jdbc.update("delete from charges_predefinies where id = ?", id);
    }

    // ---------------------------------------------------------------------

    private Charge une(Long id) {
        return jdbc.query(SELECT + " where ch.id = ?", LIGNE, id).stream().findFirst()
            .orElseThrow(() -> RessourceIntrouvableException.of("Charge", id));
    }

    private void exigerLibelleLibre(String libelle, Long sauf) {
        Integer n = jdbc.queryForObject("select count(*) from charges_predefinies where lower(libelle) = lower(?) and id <> coalesce(?, -1)",
            Integer.class, libelle, sauf);
        if (n != null && n > 0) {
            throw new IllegalArgumentException("Une charge « " + libelle + " » existe déjà.");
        }
    }

    /** Compte de la charge : le compte choisi, ou son sous-compte dédié. Seuls les comptes admis pour un décaissement. */
    private CompteOHADA compteDe(ChargeRequest r, String libelle) {
        String numero = r.compteNumero().trim();
        if (!ContrepartieTresorerie.decaissementAdmis(numero)) {
            throw new IllegalArgumentException(ContrepartieTresorerie.messageRefus(numero));
        }
        CompteOHADA choisi = comptes.findByNumero(numero)
            .orElseThrow(() -> new IllegalArgumentException("Compte " + numero + " absent du plan comptable."));
        if (!choisi.isActif()) {
            throw new IllegalArgumentException("Le compte " + numero + " est désactivé.");
        }
        if (r.sousCompte()) {
            return ComptesCreesALaDemande.parLibelle(comptes, numero, libelle);
        }
        if (!choisi.isImputable()) {
            throw new IllegalArgumentException("Le compte " + numero + " (" + choisi.getLibelle() + ") est un compte de regroupement : "
                + "choisissez un compte de saisie, ou cochez « Créer un sous-compte dédié ».");
        }
        return choisi;
    }

    private static String vide(String s) {
        return StringUtils.hasText(s) ? s.trim() : null;
    }
}
