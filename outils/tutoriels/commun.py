"""Éléments partagés par les contenus des tutoriels."""


def menu(y):
    """Encadré d'une entrée du menu latéral, d'après le centre vertical y de l'entrée (capture 1440 px de large)."""
    return [20, y - 18, 226, 36]


# Icônes de la barre du haut (soleil, aide, messagerie, notifications, compte), en pixels de la capture.
BARRE_HAUT = [1240, 8, 196, 44]
NOTIFS = [1360, 10, 40, 40]

PIED = ("Version 2.8 de l'application · captures du 4 décembre 2026, tableau de bord et analyse des ventes du 18 décembre 2026 ; "
        "texte mis à jour le 18 décembre 2026 (ONEM, total parafiscalité, charges préconfigurées, virements banque ↔ caisse)")

# Circuit d'une note de frais (décaissement), commun aux tutoriels DA, DFIN et Comptable.
CIRCUIT_NOTE = {
    'titre': "Le circuit d'une note de frais",
    'resume': "Le comptable (ou le caissier) émet la note, le DFIN la vérifie, le DA la valide et fixe sa priorité, "
              "le DFIN la transmet à la trésorerie et la caisse la paie ; l'écriture comptable est passée au paiement.",
    'etapes': [
        ('', 'Comptable', "Crée la note (Notes de frais › <b>Nouvelle note</b>) : objet, bénéficiaire, lignes avec leur compte et leur "
                          "service budgétaire, pièces jointes, puis la <b>soumet au DFIN</b>. Une dépense hors budget n'est jamais bloquée : "
                          "elle part avec la mention « hors budget » et une justification. Statut : <i>Soumise</i>."),
        ('alt', 'DFIN', "<b>Vérifie</b> la note : il peut corriger le libellé, le compte d'imputation de chaque ligne et le service, "
                        "ajouter une observation, puis la vérifier (elle part chez le DA, statut <i>Vérifiée DFIN</i>) ou la rejeter en motivant."),
        ('alt', 'DA', "<b>Valide</b> la note (<i>Validée DA</i>) ou la <b>rejette</b> en motivant. Pour une note hors budget, il motive sa "
                      "validation dans l'observation. Il fixe la <b>priorité de paiement</b> (haute, moyenne, basse)."),
        ('alt', 'DFIN', "<b>Transmet à la trésorerie</b> la note validée (<i>À payer</i>). Une note rejetée par le DA revient aussi chez lui, "
                        "pour correction ou annulation."),
        ('', 'Caisse', "<b>Paie</b> la note par caisse, banque ou mobile money (<i>Payée</i>), dans l'ordre des priorités et sans entamer la "
                       "réserve fixée par le DA pour chaque priorité : depuis la page Caisse, ou par le bouton <b>Payer</b> de la fiche de "
                       "la note, qui ouvre le paiement déjà rempli. L'écriture comptable est générée au paiement."),
        ('fin', 'Après paiement', "Le comptable suit la note dans la comptabilité. S'il a moins dépensé que prévu, l'émetteur "
                                   "<b>réduit la note</b> et rend la différence à la caisse (retour de fonds)."),
    ],
    'apres': '<table class="tableau"><tr><th>Statuts d\'une note</th><th>Qui la voit</th></tr>'
             '<tr><td>Brouillon → Soumise → Vérifiée DFIN → Validée DA → À payer → Payée · (Rejetée, Annulée)</td>'
             '<td>Le DA ne voit une note qu\'après la vérification du DFIN. Chacun voit les notes qu\'il a créées et celles '
             'qui attendent son action.</td></tr></table>',
}


# Tuile « Solde net de TVA » du tableau de bord (DFIN, DA, comptable, DG, administrateur).
TUILE_TVA = ("le <b>solde net de TVA</b> : la TVA collectée moins la TVA récupérable. « TVA due à l'État » quand le solde est à "
             "reverser, « Crédit de TVA » quand il est en votre faveur ; le détail (collectée, récupérable) est sous le montant, "
             "et un clic ouvre la balance.")


def panneaux_etat(lien_paie=False):
    """Paragraphes sur les panneaux « À payer à l'État » (IPR, INSS, INPP, ONEM) du tableau de bord, à placer après sa capture."""
    clic = (" Un clic sur un panneau ouvre le règlement de la paie (DRH › Bulletins de paie)." if lien_paie else "")
    return [
        "<b>À payer à l'État.</b> Sous ces indicateurs, quatre panneaux suivent l'<b>IPR</b> (DGI), l'<b>INSS</b> (CNSS), "
        "l'<b>INPP</b> et l'<b>ONEM</b>, chacun avec le logo de son institution. Chacun donne le montant restant à payer, calculé "
        "chaque mois depuis les bulletins de paie validés par le DRH, puis le dernier mois de paie avec son montant, son état (à "
        "payer, note en circuit, payé) et son échéance : le 15 du mois suivant." + clic,
        "À gauche des quatre panneaux, la carte <b>Total Parafiscalité</b> additionne les panneaux affichés : le reste à payer à l'État pour "
        "l'IPR, l'INSS, l'INPP et l'ONEM, et la dette en retard avec le nombre d'institutions concernées.",
        "Un mois non payé après son échéance est une <b>dette en retard</b> : le panneau passe au rouge et indique le montant, le "
        "nombre de mois et le plus ancien mois impayé. Un mois n'est réglé qu'une fois sa note de versement payée par la caisse.",
        "<b>Fiscalité fixe.</b> Si l'administrateur active ce mode (Paramètres › Fiscalité fixe), les montants ne sont plus "
        "calculés depuis les bulletins : chaque mois, à partir du mois choisi, vaut le montant mensuel fixé pour chaque "
        "institution. Un clic sur un panneau liste alors les mois à payer ; le comptable (ou le DRH) y crée la <b>note de "
        "versement</b> du mois, une par institution (DGI, CNSS, INPP, ONEM), qui suit le circuit habituel jusqu'au paiement. "
        "L'ONEM est imputé au compte 44281.",
        "L'administrateur affiche ou masque chaque panneau (Paramètres › Tableau de bord : impôts et cotisations sur salaires). "
        "En mode calculé, ils n'apparaissent que si le module DRH › Paie est actif.",
    ]


NON_CAPTURE_PANNEAUX = ("Panneaux « À payer à l'État » (IPR, INSS, INPP, ONEM) et carte « Total Parafiscalité » du tableau de bord",
                        "aucun bulletin de paie validé ni montant de fiscalité fixe dans la base des captures : les panneaux "
                        "ne s'affichent pas. Ils sont décrits d'après l'écran.")


# Virements internes du caissier (Caisse › Virement banque ↔ caisse), notifiés au DFIN, au comptable et au DA (18/12/2026).
VIREMENTS = ("Le caissier peut aussi <b>approvisionner la caisse</b> depuis une banque (retrait) ou <b>verser en banque</b> le "
             "surplus de la caisse, depuis la page Caisse (bouton « Banque ↔ caisse », avec le n° du chèque ou du bordereau). L'opération passe par le compte 585 (virements de fonds) : deux "
             "écritures, banque et caisse, sont générées aussitôt. Le DFIN, le comptable et le DA en reçoivent une "
             "notification (« Approvisionnement de la caisse » ou « Versement en banque ») avec le montant et les références.")


def section_analyse_ventes(img, fig_id):
    """Section « Analyse des ventes » (module Ventes), commune au DFIN, au DA et au comptable (18/12/2026)."""
    return {
        'id': 'analyse_ventes', 'titre': 'Analyse des ventes',
        'but': "Ventes › Analyse des ventes suit les ventes de marchandises et de services : meilleures et moins bonnes ventes, "
               "marge par article et par catégorie, tendance du chiffre d'affaires, sur la période de votre choix.",
        'figures': [
          {'id': fig_id, 'img': img, 'recadrage': (0, 0, 1440, 900), 'legende': 'Ventes › Analyse des ventes',
           'marques': [(1, ('FC',), 'g', 25), (2, ('Mois Période',), 'd', 25), (3, ('Date de référence',), 'd', 25),
                       (4, [280, 216, 274, 68], 'b', 25), (5, [566, 216, 274, 68], 'b', 25), (6, [854, 216, 274, 68], 'b', 25)],
           'etapes': [
             "[1] Affichez les montants en francs congolais ou en dollars ; choisissez [2] la <b>période</b> (semaine, mois, trimestre, "
             "semestre, année) et [3] une date de référence : la période qui la contient est analysée.",
             "En tête, [4] le <b>chiffre d'affaires</b> hors taxes, [5] le <b>coût des ventes</b> (coût réel sorti du stock à chaque vente, "
             "nul pour un service), [6] la <b>marge brute</b> et le nombre d'unités vendues.",
             "Dessous : la tendance du chiffre d'affaires jour par jour, les dix meilleures ventes, les moins vendus (un article "
             "jamais vendu sur la période y figure), la répartition par catégorie, puis le top 10 des marges et le détail par catégorie.",
           ]},
        ],
    }
