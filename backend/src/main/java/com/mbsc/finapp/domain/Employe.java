package com.mbsc.finapp.domain;

import com.mbsc.finapp.domain.enums.SituationFamiliale;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Employé MBSC (module DRH_PERSONNEL).
 *
 * <p>{@code salaireBaseUsd} porte le SALAIRE BRUT (R) au sens du formulaire
 * DEBOURS MBSC 2026, pas un salaire de base au sens strict — voir
 * {@code PayrollCalculationService} pour la formule complète qui en dérive
 * les indemnités, cotisations et net à payer.</p>
 *
 * <p>{@code conforme} : agent conforme (assujetti) à la parafiscalité (19/12/2026). Vrai : IPR, CNSS, INPP et ONEM
 * comptabilisés, déclarés et affichés au tableau de bord. Faux : la parafiscalité figure sur son bulletin de paie
 * (complet, comme pour tout agent) à titre informatif seulement (voir {@code BulletinPaie.assujettiParafiscalite}).
 * {@code superviseur} n'est plus utilisé (rotations de superviseurs retirées le 19/12/2026). {@code expatrie} route les
 * écritures comptables de paie vers les comptes "personnel non national"
 * (6621/6642) au lieu de "national" (6611/6641).</p>
 */
@Entity
@Table(name = "drh_employes")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Employe {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 30)
    private String matricule;

    @Column(name = "nom_complet", nullable = false, length = 150)
    private String nomComplet;

    /** Numéro CNSS + lettre de catégorie, texte libre (ex. "11986724408 S"). */
    @Column(length = 30)
    private String categorie;

    /** Intitule du poste occupe (ex. "Chef de chantier"), distinct de la categorie CNSS. */
    @Column(length = 100)
    private String poste;

    @Column(length = 100)
    private String affectation;

    @Column(length = 150)
    private String email;

    @Column(length = 30)
    private String telephone;

    @Column(name = "date_embauche")
    private LocalDate dateEmbauche;

    @Column(name = "date_naissance")
    private LocalDate dateNaissance;

    @Column(name = "salaire_base_usd", nullable = false, precision = 15, scale = 2)
    @Builder.Default
    private BigDecimal salaireBaseUsd = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(name = "situation_familiale", length = 20)
    private SituationFamiliale situationFamiliale;

    @Column(name = "nombre_enfants", nullable = false)
    @Builder.Default
    private Integer nombreEnfants = 0;

    @Column(length = 100)
    private String diplome;

    @Column(name = "anciennete_annees", nullable = false)
    @Builder.Default
    private Integer ancienneteAnnees = 0;

    @Column(name = "rendement_pct", nullable = false, precision = 6, scale = 2)
    @Builder.Default
    private BigDecimal rendementPct = BigDecimal.ZERO;

    @Column(nullable = false)
    @Builder.Default
    private boolean conforme = true;

    @Column(nullable = false)
    @Builder.Default
    private boolean superviseur = false;

    @Column(nullable = false)
    @Builder.Default
    private boolean expatrie = false;

    @Column(nullable = false)
    @Builder.Default
    private boolean actif = true;

    /**
     * Compte propre de l'agent sous 42211 « Personnel, rémunérations dues » (422111, 422112…), ouvert à la
     * création de la fiche (audit DRH du 15/11/2026, D-02) : la paie y crédite son net à payer, la note de paie
     * l'y débite. Nul pour une fiche sans compte : la paie retombe alors sur le collectif 42211.
     */
    @Column(name = "compte_remuneration", length = 20, unique = true)
    private String compteRemuneration;

    /**
     * Compte de prêt de l'agent (27281, 27282…), ouvert automatiquement sous 2728 à l'enregistrement de la fiche ;
     * crédité par la retenue de prêt de ses bulletins (audit DRH du 15/11/2026, D-03). À défaut, la retenue va en 2728.
     */
    /** Compte utilisateur de l'agent (V185), facultatif : au plus un agent par utilisateur. */
    @Column(name = "utilisateur_id")
    private Long utilisateurId;

    /** Photo d'identité (type passeport), facultative : chemin relatif dans le stockage de fichiers (V184). */
    @Column(name = "photo_chemin_stockage", length = 255)
    private String photoCheminStockage;

    @Column(name = "photo_type_mime", length = 100)
    private String photoTypeMime;

    @Column(name = "compte_pret", length = 20)
    private String comptePret;

    /**
     * Compte d'avances de l'agent sous 4211 « Personnel, avances » (42111, 42112…), ouvert à la création de la
     * fiche (audit DRH du 15/11/2026, D-06) : débité par la note de frais qui lui verse une avance, crédité par la
     * retenue de l'avance sur son bulletin. Nul pour une fiche sans compte : la retenue retombe sur 4211.
     */
    @Column(name = "compte_avance", length = 20, unique = true)
    private String compteAvance;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
