package com.mbsc.finapp.domain;

import com.mbsc.finapp.domain.enums.ModeleEntete;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;

/**
 * Identite visuelle et administrative de l'entreprise (ligne unique en
 * base). Affichee dans l'entete, la page de connexion et les documents
 * imprimes (notes de frais, recus, ventes...).
 */
@Entity
@Table(name = "parametres_entreprise")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ParametresEntreprise {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String nom;

    /** Nom complet si {@link #nom} est un sigle/une abreviation (ex. "MBSC" -> raison sociale complete). */
    @Column(name = "nom_complet", length = 255)
    private String nomComplet;

    @Column(length = 255)
    private String slogan;

    @Column(length = 255)
    private String adresse;

    @Column(length = 30)
    private String telephone;

    @Column(length = 255)
    private String email;

    /** Numero de Registre du Commerce et du Credit Mobilier. */
    @Column(length = 80)
    private String rccm;

    /** Préfixe des matricules des agents (V188), défini par l'administrateur ; null = création d'agent refusée. */
    @Column(name = "prefixe_matricule", length = 10)
    private String prefixeMatricule;

    @Column(name = "id_nat", length = 80)
    private String idNat;

    /** Numero d'Identification Fiscale. */
    @Column(length = 40)
    private String nif;

    /**
     * Adresse du serveur pour les applications Android (URL ou IP, ex. http://192.168.1.10), saisie par l'administrateur :
     * la page « À propos » en fait le QR scanné au premier lancement des applications (V161).
     */
    @Column(name = "adresse_serveur", length = 255)
    private String adresseServeur;

    @Column(name = "logo_chemin_stockage", length = 500)
    private String logoCheminStockage;

    @Column(name = "logo_type_mime", length = 100)
    private String logoTypeMime;

    /** Couleur de marque (hex, ex. "#15803D") appliquee au theme Vuetify et aux accents du frontend. */
    @Column(name = "couleur_primaire", nullable = false, length = 7)
    @Builder.Default
    private String couleurPrimaire = "#15803D";

    /** Modèle de papier à en-tête de tous les documents (PDF et impressions). */
    @Enumerated(EnumType.STRING)
    @Column(name = "modele_entete", nullable = false, length = 20)
    @Builder.Default
    private ModeleEntete modeleEntete = ModeleEntete.CLASSIQUE;

    /**
     * Régime de TVA : {@code false} = entreprise non assujettie, aucune TVA facturée ni
     * récupérée (le taux appliqué vaut 0 — voir TauxTvaService). Défini par l'administrateur.
     */
    @Column(name = "assujetti_tva", nullable = false)
    @Builder.Default
    private boolean assujettiTva = true;

    /**
     * Panneaux du tableau de bord « cotisations à payer à l'État » (V177) : l'administrateur affiche ou masque
     * chacun d'eux (voir {@code CotisationsEtatService}).
     */
    @Column(name = "panneau_ipr_visible", nullable = false)
    @Builder.Default
    private boolean panneauIprVisible = true;

    @Column(name = "panneau_inss_visible", nullable = false)
    @Builder.Default
    private boolean panneauInssVisible = true;

    @Column(name = "panneau_inpp_visible", nullable = false)
    @Builder.Default
    private boolean panneauInppVisible = true;

    /** Panneau ONEM (V180). */
    @Column(name = "panneau_onem_visible", nullable = false)
    @Builder.Default
    private boolean panneauOnemVisible = true;

    /**
     * Mode « Fiscalité fixe » (V178) : les montants dus à l'État (IPR, INSS, INPP) ne sont plus calculés depuis les
     * bulletins, mais fixés par l'administrateur, chaque mois à partir de {@link #fiscaliteFixeDebut} (premier jour du
     * mois). Montants mensuels en devise de base (USD). Voir {@code CotisationsEtatService}.
     */
    @Column(name = "fiscalite_fixe", nullable = false)
    @Builder.Default
    private boolean fiscaliteFixe = false;

    @Column(name = "fiscalite_fixe_debut")
    private java.time.LocalDate fiscaliteFixeDebut;

    @Column(name = "montant_fixe_ipr", nullable = false, precision = 18, scale = 2)
    @Builder.Default
    private java.math.BigDecimal montantFixeIpr = java.math.BigDecimal.ZERO;

    @Column(name = "montant_fixe_inss", nullable = false, precision = 18, scale = 2)
    @Builder.Default
    private java.math.BigDecimal montantFixeInss = java.math.BigDecimal.ZERO;

    @Column(name = "montant_fixe_inpp", nullable = false, precision = 18, scale = 2)
    @Builder.Default
    private java.math.BigDecimal montantFixeInpp = java.math.BigDecimal.ZERO;

    @Column(name = "montant_fixe_onem", nullable = false, precision = 18, scale = 2)
    @Builder.Default
    private java.math.BigDecimal montantFixeOnem = java.math.BigDecimal.ZERO;

    /**
     * Renseignements de la liasse OHADA (page de garde, fiches R1 à R3), en JSON
     * ({@link com.mbsc.finapp.dto.parametrage.InformationsLiasse}) ; facultatifs (V140).
     */
    @Column(name = "informations_liasse", columnDefinition = "text")
    private String informationsLiasse;

    @UpdateTimestamp
    @Column(name = "date_maj")
    private Instant dateMaj;
}
