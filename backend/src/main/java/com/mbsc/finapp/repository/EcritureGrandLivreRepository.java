package com.mbsc.finapp.repository;

import com.mbsc.finapp.domain.EcritureGrandLivre;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Accès au Grand Livre.
 *
 * <p>Toutes les requêtes d'agrégation et de restitution excluent les écritures
 * rattachées à une pièce encore au brouillon ({@code StatutPiece.BROUILLON}) :
 * comme dans Sage, le brouillard n'impacte aucun état tant qu'il n'est pas
 * validé. Les écritures sans pièce (flux hérités) et les pièces comptabilisées
 * ou annulées (dont l'extourne compense l'origine) restent prises en compte.</p>
 *
 * <p>NB : le filtre utilise un {@code left join} explicite sur la pièce ;
 * une navigation implicite ({@code e.piece.statut}) produirait un inner join
 * qui éliminerait à tort les écritures sans pièce.</p>
 */
public interface EcritureGrandLivreRepository extends JpaRepository<EcritureGrandLivre, Long> {

    /**
     * Rapprochement bancaire : écritures d'un compte (hors brouillons, même convention que {@link #soldePourCompte}) jusqu'à une date, encore à pointer ou
     * pointées sur le relevé donné (les écritures pointées sur un autre relevé sont exclues).
     */
    @Query("""
        select e from EcritureGrandLivre e
        left join fetch e.piece p
        left join fetch e.pointage pt
        where e.compte.id = :compteId and e.dateEcriture <= :jusquAu
          and (p is null or p.statut <> com.mbsc.finapp.domain.enums.StatutPiece.BROUILLON)
          and (pt is null or pt.releve.id = :releveId)
        order by e.dateEcriture, e.id
        """)
    List<EcritureGrandLivre> pourRapprochement(@Param("compteId") Long compteId, @Param("jusquAu") LocalDate jusquAu,
                                               @Param("releveId") Long releveId);

    /** Toutes les écritures d'un compte jusqu'à une date, hors brouillons (solde comptable du rapprochement). */
    @Query("""
        select e from EcritureGrandLivre e left join e.piece p
        where e.compte.id = :compteId and e.dateEcriture <= :jusquAu
          and (p is null or p.statut <> com.mbsc.finapp.domain.enums.StatutPiece.BROUILLON)
        """)
    List<EcritureGrandLivre> duCompteJusquAu(@Param("compteId") Long compteId, @Param("jusquAu") LocalDate jusquAu);

    List<EcritureGrandLivre> findByPointageId(Long pointageId);

    /** true si le compte a déjà été mouvementé (interdit alors sa suppression). */
    boolean existsByCompteId(Long compteId);

    /**
     * true si cette pièce porte une opération de trésorerie (caisse, banque
     * ou mobile money) : le journal de l'opération la tient pour réglée,
     * l'extourner seule désynchroniserait le solde du journal de celui du
     * grand livre — voir ComptabiliteService.annuler.
     */
    @Query("""
        select count(e) > 0 from EcritureGrandLivre e
        left join e.piece p
        left join e.transaction t
        left join e.transactionBancaire tb
        left join e.transactionMobileMoney tm
        where p.id = :pieceId
          and (t.id is not null or tb.id is not null or tm.id is not null)
    """)
    boolean existsTresorerieParPieceId(@Param("pieceId") Long pieceId);

    /**
     * Balance agregee (tous comptes) calculee a la volee depuis le Grand Livre.
     * Retourne [numeroCompte, libelle, type, totalDebit, totalCredit].
     */
    @Query("""
        select c.numero, c.libelle, c.type,
               coalesce(sum(e.debit), 0), coalesce(sum(e.credit), 0)
        from EcritureGrandLivre e
        join e.compte c
        left join e.piece p
        where (p is null or p.statut <> com.mbsc.finapp.domain.enums.StatutPiece.BROUILLON)
        group by c.numero, c.libelle, c.type
        order by c.numero
    """)
    List<Object[]> calculerBalance();

    /** Comme {@link #calculerBalance()}, arrêtée au jour donné inclus (exercice passé consulté : soldes au 31/12). */
    @Query("""
        select c.numero, c.libelle, c.type,
               coalesce(sum(e.debit), 0), coalesce(sum(e.credit), 0)
        from EcritureGrandLivre e
        join e.compte c
        left join e.piece p
        where (p is null or p.statut <> com.mbsc.finapp.domain.enums.StatutPiece.BROUILLON)
          and e.dateEcriture <= :au
        group by c.numero, c.libelle, c.type
        order by c.numero
    """)
    List<Object[]> calculerBalanceAu(@org.springframework.data.repository.query.Param("au") java.time.LocalDate au);

    /**
     * Mouvements du jour sur les comptes de trésorerie (classe 5), hors pièces en brouillon :
     * [numeroCompte, totalDebit (entrées), totalCredit (sorties)]. Widget Trésorerie de l'écran d'accueil.
     */
    @Query("""
        select c.numero, coalesce(sum(e.debit), 0), coalesce(sum(e.credit), 0)
        from EcritureGrandLivre e
        join e.compte c
        left join e.piece p
        where (p is null or p.statut <> com.mbsc.finapp.domain.enums.StatutPiece.BROUILLON)
          and c.numero like '5%'
          and e.dateEcriture = :jour
        group by c.numero
    """)
    List<Object[]> mouvementsTresorerieDu(@org.springframework.data.repository.query.Param("jour") java.time.LocalDate jour);

    /**
     * Solde du compte dont le numéro commence par le préfixe donné, en
     * convention des comptes d'ACTIF (trésorerie) : solde = débits - crédits.
     * Un encaissement (débit caisse) augmente donc le solde, un décaissement
     * (crédit caisse) le diminue. Exclut les brouillons.
     */
    @Query("""
        select coalesce(sum(e.debit), 0) - coalesce(sum(e.credit), 0)
        from EcritureGrandLivre e
        join e.compte c
        left join e.piece p
        where c.numero like :prefixe%
          and (p is null or p.statut <> com.mbsc.finapp.domain.enums.StatutPiece.BROUILLON)
    """)
    BigDecimal soldePourCompte(@Param("prefixe") String prefixe);

    /**
     * Solde (débits − crédits) d'un compte précis, numéro exact et non préfixe (42111 ne compte pas 421110…), hors
     * brouillons : pièces comptabilisées ou annulées (l'extourne compense l'origine) et opérations de trésorerie
     * sans pièce. Sert à l'avance ouverte d'un agent (audit DRH du 15/11/2026, D-06).
     */
    @Query("""
        select coalesce(sum(e.debit), 0) - coalesce(sum(e.credit), 0)
        from EcritureGrandLivre e
        join e.compte c
        left join e.piece p
        where c.numero = :numero
          and (p is null or p.statut <> com.mbsc.finapp.domain.enums.StatutPiece.BROUILLON)
    """)
    BigDecimal soldeDuCompte(@Param("numero") String numero);

    /**
     * Lignes du Grand Livre ordonnees par date puis identifiant, avec le compte
     * et la transaction charges (evite les N+1 a l'affichage).
     */
    @Query("""
        select e from EcritureGrandLivre e
        join fetch e.compte
        left join fetch e.transaction
        left join fetch e.piece p
        where (p is null or p.statut <> com.mbsc.finapp.domain.enums.StatutPiece.BROUILLON)
        order by e.dateEcriture desc, e.id desc
    """)
    List<EcritureGrandLivre> listerAvecDetails();

    /**
     * Lignes du grand livre pour un compte (préfixe) sur une période.
     */
    @Query("""
        select e from EcritureGrandLivre e
        join fetch e.compte c
        left join fetch e.piece p
        left join fetch e.transaction
        where c.numero like :prefixe%
          and e.dateEcriture >= :du
          and e.dateEcriture <= :au
          and (p is null or p.statut <> com.mbsc.finapp.domain.enums.StatutPiece.BROUILLON)
        order by e.dateEcriture asc, e.id asc
    """)
    List<EcritureGrandLivre> grandLivreParCompte(@Param("prefixe") String prefixe,
                                                 @Param("du") LocalDate du,
                                                 @Param("au") LocalDate au);

    /**
     * Mouvements d'un compte (préfixe) sur une période avec tout ce que le rapport de caisse affiche — pièce, opération de
     * caisse (reçu, horodatage) et son caissier — en une seule requête (pas de N+1 sur un mois de mouvements). Hors
     * brouillons, comme {@link #grandLivreParCompte}.
     */
    @Query("""
        select e from EcritureGrandLivre e
        join fetch e.compte c
        left join fetch e.piece p
        left join fetch e.transaction t
        left join fetch t.caissier
        where c.numero like :prefixe%
          and e.dateEcriture >= :du
          and e.dateEcriture <= :au
          and (p is null or p.statut <> com.mbsc.finapp.domain.enums.StatutPiece.BROUILLON)
        order by e.dateEcriture asc, e.id asc
    """)
    List<EcritureGrandLivre> mouvementsDeCaisse(@Param("prefixe") String prefixe,
                                                @Param("du") LocalDate du,
                                                @Param("au") LocalDate au);

    /**
     * Mouvements d'un compte de tresorerie (caisse, banque, mobile money) sur une periode, avec l'operation et la note de
     * frais qui les portent : le journal des comptes (voir JournalCompteService).
     */
    @Query("""
        select e from EcritureGrandLivre e
        join fetch e.compte c
        left join fetch e.piece p
        left join fetch e.transaction t
        left join fetch t.noteFrais
        left join fetch e.transactionBancaire tb
        left join fetch tb.noteFrais
        left join fetch e.transactionMobileMoney tm
        left join fetch tm.noteFrais
        where c.numero like :prefixe%
          and e.dateEcriture >= :du
          and e.dateEcriture <= :au
          and (p is null or p.statut <> com.mbsc.finapp.domain.enums.StatutPiece.BROUILLON)
        order by e.dateEcriture asc, e.id asc
    """)
    List<EcritureGrandLivre> mouvementsDuCompte(@Param("prefixe") String prefixe,
                                                @Param("du") LocalDate du,
                                                @Param("au") LocalDate au);

    /** Lignes, avec leur compte, des pièces données : les contreparties des mouvements de caisse. */
    @Query("""
        select e from EcritureGrandLivre e
        join fetch e.compte
        where e.piece.id in :pieceIds
    """)
    List<EcritureGrandLivre> lignesDesPieces(@Param("pieceIds") java.util.Collection<Long> pieceIds);

    /** Lignes, avec leur compte, des opérations de caisse données (écritures anciennes, sans pièce). */
    @Query("""
        select e from EcritureGrandLivre e
        join fetch e.compte
        where e.transaction.id in :transactionIds
    """)
    List<EcritureGrandLivre> lignesDesTransactions(@Param("transactionIds") java.util.Collection<Long> transactionIds);

    /**
     * Cumul débit/crédit avant la date de début (report à nouveau).
     * Retourne [totalDebit, totalCredit].
     */
    @Query("""
        select coalesce(sum(e.debit), 0), coalesce(sum(e.credit), 0)
        from EcritureGrandLivre e
        join e.compte c
        left join e.piece p
        where c.numero like :prefixe%
          and e.dateEcriture < :du
          and (p is null or p.statut <> com.mbsc.finapp.domain.enums.StatutPiece.BROUILLON)
    """)
    Object[] soldeAnterieur(@Param("prefixe") String prefixe, @Param("du") LocalDate du);

    /**
     * Report à nouveau du grand livre d'un compte, aligné sur la balance à 6 colonnes
     * ({@link #soldesOuvertureParCompte}) : tout ce qui précède {@code du}, plus les pièces marquées « solde
     * d'ouverture » (reprise des à-nouveaux) datées dans la période. Une reprise datée avant {@code du} n'est
     * comptée qu'une fois (branches en OR). Retourne [totalDebit, totalCredit].
     */
    @Query("""
        select coalesce(sum(e.debit), 0), coalesce(sum(e.credit), 0)
        from EcritureGrandLivre e
        join e.compte c
        left join e.piece p
        where c.numero like :prefixe%
          and (e.dateEcriture < :du or (p.soldeOuverture = true and e.dateEcriture <= :au))
          and (p is null or p.statut <> com.mbsc.finapp.domain.enums.StatutPiece.BROUILLON)
    """)
    Object[] reportANouveauAvecOuverture(@Param("prefixe") String prefixe, @Param("du") LocalDate du,
                                         @Param("au") LocalDate au);

    /**
     * Lignes du grand livre d'un compte sur la période, hors reprise des à-nouveaux (déjà comptée dans le report :
     * voir {@link #reportANouveauAvecOuverture}).
     */
    @Query("""
        select e from EcritureGrandLivre e
        join fetch e.compte c
        left join fetch e.piece p
        left join fetch e.transaction
        where c.numero like :prefixe%
          and e.dateEcriture >= :du
          and e.dateEcriture <= :au
          and (p is null or p.statut <> com.mbsc.finapp.domain.enums.StatutPiece.BROUILLON)
          and (p is null or p.soldeOuverture = false)
        order by e.dateEcriture asc, e.id asc
    """)
    List<EcritureGrandLivre> mouvementsGrandLivreParCompte(@Param("prefixe") String prefixe,
                                                           @Param("du") LocalDate du,
                                                           @Param("au") LocalDate au);

    /**
     * Balance de vérification sur une période.
     * Retourne [numeroCompte, libelle, type, totalDebit, totalCredit].
     */
    @Query("""
        select c.numero, c.libelle, c.type,
               coalesce(sum(e.debit), 0), coalesce(sum(e.credit), 0)
        from EcritureGrandLivre e
        join e.compte c
        left join e.piece p
        where e.dateEcriture >= :du and e.dateEcriture <= :au
          and (p is null or p.statut <> com.mbsc.finapp.domain.enums.StatutPiece.BROUILLON)
        group by c.numero, c.libelle, c.type
        order by c.numero
    """)
    List<Object[]> balanceVerification(@Param("du") LocalDate du, @Param("au") LocalDate au);

    /**
     * Mouvements agrégés par compte sur une période (avec la classe OHADA),
     * pour le compte de résultat.
     *
     * <p>Les pièces marquées « solde d'ouverture » sont exclues : une reprise
     * d'à-nouveaux est datée du premier jour de l'exercice, donc à l'intérieur
     * de la période, mais ne constitue pas un flux de celle-ci — la compter
     * ici transformerait une reprise de charge ou de produit en résultat de
     * l'exercice. Elle est restituée par {@link #soldesOuvertureParCompte}.</p>
     *
     * <p>La pièce de clôture de l'exercice est exclue elle aussi : elle solde les classes 6, 7 et 8 vers le
     * compte 13 et ramènerait à zéro le résultat de l'exercice clos (audit SYSCOHADA du 10/11/2026, C-04).</p>
     *
     * Retourne [numero, libelle, type, classe, totalDebit, totalCredit].
     */
    @Query("""
        select c.numero, c.libelle, c.type, c.classe,
               coalesce(sum(e.debit), 0), coalesce(sum(e.credit), 0)
        from EcritureGrandLivre e
        join e.compte c
        left join e.piece p
        where e.dateEcriture >= :du and e.dateEcriture <= :au
          and (p is null or p.statut <> com.mbsc.finapp.domain.enums.StatutPiece.BROUILLON)
          and (p is null or p.soldeOuverture = false)
          and (p is null or p.clotureExercice = false)
        group by c.numero, c.libelle, c.type, c.classe
        order by c.numero
    """)
    List<Object[]> mouvementsParCompte(@Param("du") LocalDate du, @Param("au") LocalDate au);

    /**
     * Cumul par compte jusqu'à une date incluse (avec la classe OHADA), pour le
     * bilan. Retourne [numero, libelle, type, classe, totalDebit, totalCredit].
     */
    @Query("""
        select c.numero, c.libelle, c.type, c.classe,
               coalesce(sum(e.debit), 0), coalesce(sum(e.credit), 0)
        from EcritureGrandLivre e
        join e.compte c
        left join e.piece p
        where e.dateEcriture <= :au
          and (p is null or p.statut <> com.mbsc.finapp.domain.enums.StatutPiece.BROUILLON)
        group by c.numero, c.libelle, c.type, c.classe
        order by c.numero
    """)
    List<Object[]> cumulParCompte(@Param("au") LocalDate au);

    /**
     * Soldes d'ouverture par compte (avec la classe OHADA). Pendant de
     * {@link #mouvementsParCompte} pour la partie « soldes d'ouverture » d'une
     * balance à 6 colonnes. Deux sources l'alimentent :
     * <ul>
     *   <li>tout ce qui précède la période ({@code dateEcriture < du}) —
     *       l'antériorité comptable ordinaire ;</li>
     *   <li>les pièces explicitement marquées « solde d'ouverture », même
     *       datées dans la période : c'est la reprise des à-nouveaux, saisie
     *       au premier jour de l'exercice.</li>
     * </ul>
     *
     * <p>Les deux branches sont alternatives (OR) sur une même ligne : une
     * reprise datée avant {@code du} n'est donc jamais comptée deux fois.
     * La borne {@code <= au} évite qu'une reprise saisie pour un exercice
     * futur ne remonte dans la période courante.</p>
     *
     * Retourne [numero, libelle, type, classe, totalDebit, totalCredit].
     */
    @Query("""
        select c.numero, c.libelle, c.type, c.classe,
               coalesce(sum(e.debit), 0), coalesce(sum(e.credit), 0)
        from EcritureGrandLivre e
        join e.compte c
        left join e.piece p
        where (e.dateEcriture < :du
               or (p.soldeOuverture = true and e.dateEcriture <= :au))
          and (p is null or p.statut <> com.mbsc.finapp.domain.enums.StatutPiece.BROUILLON)
        group by c.numero, c.libelle, c.type, c.classe
        order by c.numero
    """)
    List<Object[]> soldesOuvertureParCompte(@Param("du") LocalDate du, @Param("au") LocalDate au);

    /**
     * Journal complet jusqu'à une date, trié chronologiquement : sert de
     * pièce jointe d'audit à l'export Excel des états financiers (feuille
     * « Journal »).
     */
    @Query("""
        select e from EcritureGrandLivre e
        join fetch e.compte
        left join fetch e.piece p
        where e.dateEcriture <= :au
          and (p is null or p.statut <> com.mbsc.finapp.domain.enums.StatutPiece.BROUILLON)
        order by e.dateEcriture asc, e.id asc
    """)
    List<EcritureGrandLivre> journalJusqua(@Param("au") LocalDate au);

    /**
     * Solde net (debit - credit) d'un compte precis sur une piece precise :
     * sert a retrouver, au centime pres, le montant exact deja porte au
     * compte client lors de la vente d'origine plutot que de le recalculer
     * (une reconversion independante pourrait diverger d'un centime par
     * arrondi et laisser un residu sur la creance soldee).
     */
    @Query("""
        select coalesce(sum(e.debit), 0) - coalesce(sum(e.credit), 0)
        from EcritureGrandLivre e
        join e.compte c
        where e.piece.id = :pieceId and c.numero = :numero
    """)
    BigDecimal soldePourPieceEtCompte(@Param("pieceId") Long pieceId, @Param("numero") String numero);

    /**
     * Mouvements mensuels d'une periode par compte des classes budgetaires (2, 6, 7, 8) et par service, pour le
     * suivi budgetaire : [numero, type, mois (1-12), serviceId (null : aucun), debit, credit]. Memes ecritures que
     * le grand livre (pieces non brouillon et operations de tresorerie), sans les a-nouveaux, les reevaluations
     * latentes de change ni la piece de cloture de l'exercice (qui solde les classes 6 et 7 vers le resultat et
     * annulerait le realise de l'annee).
     *
     * <p>Le service est celui de la note de frais que l'operation de tresorerie (caisse, banque, mobile money) a
     * payee — ou, pour un retour de fonds en caisse, celui de la note reduite (le retour diminue le realise du service
     * qui avait engage la depense) ; une ecriture sans note, ou d'une note sans service, n'en a pas.</p>
     *
     * <p>7e colonne (V162) : budget secondaire de cette note (null : budget principal ; 0 : déclarée hors budget, V163).</p>
     */
    @Query("""
        select c.numero, c.type, extract(month from e.dateEcriture), coalesce(sc.id, sr.id, sb.id, sm.id),
               coalesce(sum(e.debit), 0), coalesce(sum(e.credit), 0),
               coalesce(bc.id, br.id, bb.id, bm.id,
                        case when nc.horsBudget = true or nr.horsBudget = true or nb.horsBudget = true or nm.horsBudget = true
                             then 0L end)
        from EcritureGrandLivre e
        join e.compte c
        left join e.piece p
        left join e.transaction tc left join tc.noteFrais nc left join nc.service sc left join nc.budgetSecondaire bc
        left join tc.noteRetour nr left join nr.service sr left join nr.budgetSecondaire br
        left join e.transactionBancaire tb left join tb.noteFrais nb left join nb.service sb left join nb.budgetSecondaire bb
        left join e.transactionMobileMoney tm left join tm.noteFrais nm left join nm.service sm left join nm.budgetSecondaire bm
        where e.dateEcriture >= :du and e.dateEcriture <= :au
          and c.classe in (2, 6, 7, 8)
          and (p is null or (p.statut <> com.mbsc.finapp.domain.enums.StatutPiece.BROUILLON
                             and p.soldeOuverture = false
                             and p.reevaluationDevise = false
                             and p.clotureExercice = false))
        group by c.numero, c.type, extract(month from e.dateEcriture), coalesce(sc.id, sr.id, sb.id, sm.id),
                 coalesce(bc.id, br.id, bb.id, bm.id,
                          case when nc.horsBudget = true or nr.horsBudget = true or nb.horsBudget = true or nm.horsBudget = true
                               then 0L end)
    """)
    List<Object[]> mouvementsMensuelsBudgetaires(@Param("du") LocalDate du, @Param("au") LocalDate au);

    /**
     * Comptabilité analytique (SYSCOHADA classe 9, comptes 92 à 99) :
     * mouvements agrégés par compte sur une période.
     * Retourne [numero, totalDebit, totalCredit].
     */
    @Query("""
        select c.numero, coalesce(sum(e.debit), 0), coalesce(sum(e.credit), 0)
        from EcritureGrandLivre e
        join e.compte c
        left join e.piece p
        where c.classe = 9 and c.numero >= '92' and c.numero < '9A'
          and e.dateEcriture >= :du and e.dateEcriture <= :au
          and (p is null or p.statut <> com.mbsc.finapp.domain.enums.StatutPiece.BROUILLON)
        group by c.numero
    """)
    List<Object[]> mouvementsAnalytiques(@Param("du") LocalDate du, @Param("au") LocalDate au);

    /**
     * Comptabilité analytique : cumuls débit/crédit antérieurs à {@code du}
     * (report à nouveau), par compte 92 à 99.
     * Retourne [numero, totalDebit, totalCredit].
     */
    @Query("""
        select c.numero, coalesce(sum(e.debit), 0), coalesce(sum(e.credit), 0)
        from EcritureGrandLivre e
        join e.compte c
        left join e.piece p
        where c.classe = 9 and c.numero >= '92' and c.numero < '9A'
          and e.dateEcriture < :du
          and (p is null or p.statut <> com.mbsc.finapp.domain.enums.StatutPiece.BROUILLON)
        group by c.numero
    """)
    List<Object[]> soldesAnterieursAnalytiques(@Param("du") LocalDate du);
}
