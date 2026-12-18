"""Tutoriel du Directeur administratif (DA). Captures : MBSC_MDP='…' python capturer.py contenu_da <identifiant DA>"""
from commun import section_analyse_ventes, VIREMENTS, BARRE_HAUT, CIRCUIT_NOTE, NON_CAPTURE_PANNEAUX, NOTIFS, PIED, TUILE_TVA, menu, panneaux_etat

META = {
    'titre_html': 'Tutoriel DA M-FINAPP',
    'titre_couv': 'Le DA<br>dans M-FINAPP',
    'sous_titre': "Tutoriel illustré pour le Directeur administratif : validation des notes de frais, priorités de paiement, "
                  "approbation des budgets, trésorerie, comptabilité et clôture.",
    'pied': PIED,
    'pied_page': 'Tutoriel DA',
    'compte': "Les captures ont été prises avec le compte du DA (rôle DA).",
    'fichier': 'Tutoriel_DA_M-FINAPP.pdf',
}

CAPTURES = [
    {'nom': 'd01_tableau_bord', 'url': '/dashboard', 'attente': 8000},
    {'nom': 'd02_notes', 'url': '/notes-frais'},
    {'nom': 'd03_seuils', 'url': '/notes-frais/parametres-priorite'},
    {'nom': 'd04_budgets', 'url': '/budgets'},
    {'nom': 'd05_budget', 'url': '/budgets/14', 'hauteur': 1700, 'attente': 7000},
    {'nom': 'd06_consolide', 'url': '/budgets/consolide'},
    {'nom': 'd07_journal_caisse', 'url': '/caisse/journal'},
    {'nom': 'd08_journal_comptes', 'url': '/comptabilite/journal-compte'},
    {'nom': 'd09_cloture', 'url': '/comptabilite/cloture', 'hauteur': 1000},
    {'nom': 'd10_editions', 'url': '/comptabilite/editions', 'attente': 6000},
    {'nom': 'd11_projets', 'url': '/logistique/projets'},
    {'nom': 'd12_notifications', 'url': '/dashboard', 'actions': [('bouton', 'Notifications')]},
    {'nom': 'd13_analyse_ventes', 'url': '/ventes/analyses', 'attente': 8000},
]

ETROITES = set()

SECTIONS = [
  {
    'id': 'reperes', 'titre': 'Se repérer : le tableau de bord du DA',
    'but': "Le tableau de bord résume la trésorerie disponible, les notes qui attendent votre décision, le résultat net, le solde "
           "de TVA, l'exécution du budget et les impôts et cotisations sur salaires à payer à l'État (IPR, INSS, INPP et ONEM). Le menu de gauche donne accès aux notes de frais, aux seuils de priorité, à la trésorerie, "
           "aux budgets, puis aux rubriques Comptabilité, Logistique, Patrimoine et Transport, en consultation.",
    'figures': [
      {'id': 'f01', 'img': 'd01_tableau_bord', 'legende': 'Tableau de bord',
       'marques': [(1, menu(234), 'd', 50), (2, menu(275), 'd', 50), (3, menu(357), 'd', 50), (4, menu(398), 'd', 50),
                   (5, ('Trésorerie disponible',), 'b', 40), (6, ('À traiter par vous',), 'g', 40), (7, ('Solde net de TVA',), 'g', 40),
                   (8, ('Budget exécuté',), 'g', 40), (9, ('Voir toutes les notes',), 'h', 40), (10, BARRE_HAUT, 'b', 40)],
       'etapes': [
         "Le menu : [1] <b>Notes de frais</b>, [2] <b>Seuils de priorité</b>, [3] <b>Trésorerie</b> (journaux de caisse et de banque) et [4] <b>Budgets</b>. Plus bas, les rubriques Comptabilité, Logistique, Patrimoine et Transport se déplient d'un clic.",
         "[5] La <b>trésorerie disponible</b>, répartie entre la caisse et les banques.",
         "[6] <b>À traiter par vous</b> : le nombre de notes qui attendent votre validation. Dessous, le résultat net.",
         "[7] " + TUILE_TVA[0].upper() + TUILE_TVA[1:],
         "[8] L'exécution du budget de l'année.",
         "[9] La liste <b>Notes à traiter</b> reprend ces notes ; <b>Voir toutes les notes</b> ouvre la page des notes de frais.",
         "[10] En haut à droite : affichage clair ou nuit, aide, messagerie interne, notifications et votre compte.",
       ]},
    ],
    'apres': panneaux_etat(),
  },
  {
    'id': 'notes', 'titre': 'Valider les notes de frais',
    'but': "Le DA prend la décision finale sur chaque note de frais vérifiée par le DFIN : il la valide ou la rejette, "
           "puis fixe sa priorité de paiement.",
    'figures': [
      {'id': 'f02', 'img': 'd02_notes', 'recadrage': (0, 0, 1440, 560), 'legende': 'Notes de frais',
       'marques': [(1, ('Vérifiée DFIN',), 'h', 35), (2, ('Validée DA',), 'h', 35), (3, ('Toute période',), 'b', 60),
                   (4, ('Rechercher une note par sa référence',), 'b', 40), (5, ('Tableau',), 'b', 50)],
       'etapes': [
         "Vous ne voyez une note qu'après la vérification du DFIN. [1] Le filtre <b>Vérifiée DFIN</b> affiche celles qui attendent votre décision ; [2] <b>Validée DA</b>, celles que vous avez validées.",
         "[3] <b>Toute période</b> lève le filtre de dates ; [4] recherchez une note par référence, libellé, bénéficiaire ou compte imputé.",
         "[5] Affichez les notes en cartes ou en tableau. Cliquez sur une note pour l'ouvrir.",
       ]},
    ],
    'apres': [
      "<b>Sur la fiche d'une note vérifiée</b>, lisez les lignes, les pièces jointes et les observations du DFIN, puis choisissez dans le panneau d'actions :",
      "• <b>Valider (DA)</b> : la note revient au DFIN, qui la transmet à la trésorerie. Si la note n'est pas couverte par le budget, le bouton devient <b>Valider hors budget (DA)</b> : motivez votre décision dans le champ Observation.",
      "• <b>Rejeter (DA)</b> : un motif est demandé ; la note revient au DFIN pour correction ou annulation.",
      "• Une fois la note validée : choisissez la <b>Priorité de paiement</b> (haute, moyenne ou basse), puis <b>Définir la priorité</b>. Le caissier paie d'abord les notes prioritaires. <b>Ajouter une observation</b> laisse un commentaire visible par l'émetteur et le DFIN.",
      "Tout cela se fait aussi depuis l'application Android ; une notification vous prévient de chaque note à valider.",
    ],
  },
  {
    'id': 'seuils', 'titre': 'Seuils de priorité',
    'but': "Vous seul fixez la réserve de trésorerie à préserver pour chaque priorité de note : une note ne peut être payée "
           "que si le solde du canal de paiement (caisse, banque ou mobile money) reste, après paiement, au-dessus du seuil de sa priorité.",
    'figures': [
      {'id': 'f03', 'img': 'd03_seuils', 'recadrage': (260, 60, 1440, 760), 'legende': 'Notes de frais › Seuils de priorité',
       'marques': [(1, [398, 172, 900, 174], 'b', 25), (2, ('$ Priorité BASSE',), 'b', 50), (3, ('$ Priorité MOYENNE',), 'b', 50),
                   (4, ('$ Priorité HAUTE',), 'b', 50), (5, ('Enregistrer',), 'g', 50)],
       'etapes': [
         "[1] Le rappel de la règle : elle s'applique aux trois canaux et s'ajoute à l'ordre de paiement (haute, puis moyenne, puis basse).",
         "Saisissez en dollars la réserve minimale pour [2] la priorité <b>basse</b>, [3] la priorité <b>moyenne</b> et [4] la priorité <b>haute</b>. 0 signifie aucune restriction. En principe, le seuil des notes basses est le plus élevé et celui des notes hautes vaut 0, pour ne jamais bloquer une urgence.",
         "Le cadre « Exemple avec vos valeurs actuelles » montre l'effet des seuils sur un cas concret. [5] <b>Enregistrer</b>.",
       ]},
    ],
  },
  {
    'id': 'budgets', 'titre': 'Budgets : approuver et suivre',
    'but': "Les budgets sont élaborés par le comptable ou le DFIN, vérifiés par le DFIN puis approuvés par le DA ; le DFIN les met "
           "ensuite en exécution. Un budget en exécution contrôle les notes de frais de sa période.",
    'figures': [
      {'id': 'f04', 'img': 'd04_budgets', 'recadrage': (0, 0, 1440, 640), 'legende': 'Budgets',
       'marques': [(1, ('Budgets',), 'b', 40), (2, ('Budget consolidé',), 'b', 40), (3, ('Services budgétaires',), 'b', 40),
                   (4, [280, 273, 1136, 84], 'b', 30), (5, [280, 375, 420, 225], 'd', 60)],
       'etapes': [
         "Trois onglets : [1] la liste des <b>budgets</b>, [2] le <b>budget consolidé</b> et [3] les <b>services budgétaires</b>.",
         "[4] Une alerte signale le mois sans budget principal en exécution : les notes de ce mois sont alors « hors budget » et vous devrez motiver leur validation.",
         "[5] Chaque carte donne la référence, le type (principal ou secondaire, ici le budget d'un projet), le statut, la période, les produits, charges et résultat prévus, et le taux de dépenses réalisées. Cliquez pour ouvrir le budget.",
       ]},
      {'id': 'f05', 'img': 'd05_budget', 'recadrage': (0, 0, 1440, 1250), 'legende': "Fiche d'un budget",
       'marques': [(1, ('En exécution',), 'b', 40), (2, [280, 172, 1136, 262], 'b', 20), (3, ('Imprimer',), 'g', 50),
                   (4, [280, 527, 1136, 155], 'b', 20), (5, [280, 697, 1136, 128], 'b', 20), (6, ('Charges',), 'h', 40)],
       'etapes': [
         "[1] Le <b>statut</b> du budget. Quand il est <i>Soumis</i> (vérifié par le DFIN), les boutons <b>Approuver</b> et <b>Rejeter</b> apparaissent ici : une fenêtre vous demande alors un commentaire ou un motif.",
         "[2] Pour le budget d'un projet, un encadré explique comment se lisent l'engagé et l'exécuté.",
         "[3] <b>Imprimer</b> ou enregistrer le budget en PDF.",
         "[4] Qui l'a élaboré, soumis, approuvé, depuis quand il est en exécution et la période couverte.",
         "[5] Les <b>modifications depuis la soumission</b>, ligne par ligne, avec l'écart : vous voyez ce qui a changé avant de décider.",
         "[6] Plus bas, les synthèses (produits, charges, résultat, investissements, hors budget), les graphiques d'analyse et le budget détaillé compte par compte.",
       ]},
      {'id': 'f06', 'img': 'd06_consolide', 'recadrage': (0, 0, 1440, 700), 'legende': 'Budget consolidé',
       'marques': [(1, [280, 222, 1136, 70], 'b', 30), (2, [280, 330, 1136, 140], 'b', 20), (3, ('Imprimer',), 'b', 50)],
       'etapes': [
         "Tous les budgets en exécution de l'exercice, principal et projets, additionnés compte par compte.",
         "[1] Les totaux : dépenses prévues, engagé, réalisé, disponible et taux d'exécution. [2] Le détail par budget, puis par compte de charges et d'investissement.",
         "[3] <b>Imprimer</b> le budget consolidé.",
       ]},
    ],
  },
  {
    'id': 'tresorerie', 'titre': 'Trésorerie : journaux de caisse et de banque',
    'but': "Le DA consulte les écritures passées par la caisse et par la banque, et imprime les rapports de caisse.",
    'figures': [
      {'id': 'f07', 'img': 'd07_journal_caisse', 'recadrage': (0, 0, 1440, 760), 'legende': 'Trésorerie › Journal de caisse',
       'marques': [(1, ('Journal de caisse',), 'b', 40), (2, ('Journal de banque',), 'b', 40), (3, ('USD',), 'b', 50),
                   (4, ('Rapport du jour',), 'b', 40), (5, ('Rapport du mois',), 'b', 40), (6, ('Du',), 'b', 40)],
       'etapes': [
         "[1] <b>Journal de caisse</b> et [2] <b>journal de banque</b> : les écritures de la plus récente à la plus ancienne.",
         "[3] Affichez les montants en dollars ou en francs.",
         "Le rapport de caisse donne les entrées, les sorties et le solde : [4] du jour, de la semaine ou [5] du mois, avec impression PDF.",
         "[6] Choisissez la période ; les totaux (pièces, débit, crédit) suivent. Cliquez sur une pièce pour voir son détail.",
       ]},
    ],
  },
  {
    'id': 'comptabilite', 'titre': 'Comptabilité : consultation',
    'but': "Le DA consulte les livres sans les modifier : journal des comptes, comptabilité analytique, régularisations, "
           "éditions comptables et piste d'audit.",
    'figures': [
      {'id': 'f08', 'img': 'd08_journal_comptes', 'recadrage': (0, 0, 1440, 640), 'legende': 'Grand livre et journaux › Journal des comptes',
       'marques': [(1, ('571 — Caisse siege social Compte',), 'b', 40), (2, ('Du',), 'b', 40), (3, ('Mois précédent',), 'b', 40),
                   (4, ('Rechercher (note, objet, bénéficiaire, compte, pièce)',), 'b', 30), (5, ('Entrées',), 'b', 40), (6, ('Imprimer',), 'b', 40)],
       'etapes': [
         "[1] Choisissez le <b>compte</b> (caisse, banque, fournisseur…) et [2] la période, ou [3] passez d'un mois à l'autre.",
         "[4] Recherchez par note, objet, bénéficiaire, compte ou pièce ; [5] affichez toutes les lignes, les entrées ou les sorties.",
         "Chaque ligne donne la note, l'objet, le bénéficiaire, le compte, l'entrée, la sortie et le solde cumulé. [6] <b>Imprimer</b>.",
       ]},
      {'id': 'f10', 'img': 'd10_editions', 'recadrage': (0, 0, 1440, 640), 'legende': "Éditions et piste d'audit",
       'marques': [(1, ('Grand livre général',), 'b', 40), (2, ('Centralisation des journaux',), 'b', 40), (3, ('Journal des événements',), 'b', 40),
                   (4, ('Afficher',), 'b', 40), (5, ('Imprimer',), 'b', 40), (6, ('Fichier des écritures (CSV)',), 'b', 30)],
       'etapes': [
         "Les livres obligatoires : [1] le <b>grand livre général</b>, [2] la <b>centralisation des journaux</b> et [3] le <b>journal des événements</b> (piste d'audit).",
         "Choisissez la période et, si besoin, un compte, puis [4] <b>Afficher</b>. [5] <b>Imprimer</b> ou [6] exporter le <b>fichier des écritures</b> en CSV.",
       ]},
    ],
  },
  {
    'id': 'cloture', 'titre': 'Clôture : approuver les demandes du DFIN',
    'but': "La clôture se fait en double validation : le DFIN demande, le DA (ou le DG) approuve. Cela vaut pour le recul du "
           "verrou de période et pour la clôture définitive de l'exercice.",
    'figures': [
      {'id': 'f09', 'img': 'd09_cloture', 'recadrage': (0, 0, 1440, 900), 'legende': 'Régularisations et clôture › Clôture',
       'marques': [(1, [297, 225, 560, 160], 'b', 20), (2, ('Le DFIN déplace le verrou ; le DA ou le DG approuv',), 'b', 30),
                   (3, ('Exercice clos au',), 'b', 30), (4, ('Vérifier les contrôles',), 'd', 40), (5, ('Motif (obligatoire)',), 'h', 30),
                   (6, ("Autoriser l'auto-validation",), 'd', 40)],
       'etapes': [
         "[1] L'état actuel : date du verrou de période et dernier exercice clôturé définitivement.",
         "[2] <b>Verrou de période</b> : le DFIN déplace le verrou ; s'il demande de le reculer, la demande vous arrive avec les boutons <b>Approuver</b> et <b>Refuser</b>.",
         "[3] <b>Clôture de l'exercice</b> : la date de fin d'exercice et [4] <b>Vérifier les contrôles</b> avant clôture. La clôture (réévaluation des devises, soldage des classes 6, 7 et 8, verrou définitif, archive des livres) s'exécute quand le DA ou le DG approuve la demande du DFIN.",
         "<b>Validation des pièces par une autre personne</b> : celui qui saisit une pièce ne la comptabilise pas lui-même. Pour une exception, [5] saisissez un motif et [6] <b>Autoriser l'auto-validation</b>. Tout changement est gardé dans l'historique.",
       ]},
    ],
  },
  {
    'id': 'consultation', 'titre': 'Logistique, patrimoine et transport : consultation',
    'but': "Le DA consulte les rubriques Logistique, Patrimoine et Transport : projets et leurs budgets, stock, fournisseurs, "
           "immobilisations, consommables, véhicules. Il n'y saisit rien.",
    'figures': [
      {'id': 'f11', 'img': 'd11_projets', 'recadrage': (0, 0, 1440, 340), 'legende': 'Logistique › Projets',
       'marques': [(1, [281, 205, 120, 50], 'b', 25), (2, ('Exécuté par le DFIN',), 'b', 25), (3, ('Stock des projets',), 'b', 40), (4, ('Excel',), 'b', 40)],
       'etapes': [
         "Chaque projet de la logistique : [1] son nom et son code, [2] l'étape de son <b>budget</b> dans le circuit (chez le DFIN, chez le DA, validé, exécuté…), le prévu, le payé et le reste.",
         "[3] Le <b>stock des projets</b> (biens payés pas encore affectés) et [4] l'export <b>Excel</b>. Cliquez sur un projet pour voir ses besoins et sa fiche de stock.",
       ]},
    ],
  },
  section_analyse_ventes('d13_analyse_ventes', 'f13'),
  {
    'id': 'notifications', 'titre': 'Notifications et messagerie',
    'but': "La cloche signale ce qui vous attend et ce qui vient de se passer ; la messagerie interne permet d'échanger avec les autres agents.",
    'figures': [
      {'id': 'f12', 'img': 'd12_notifications', 'recadrage': (840, 0, 1440, 420), 'legende': 'Notifications',
       'marques': [(1, NOTIFS, 'g', 40), (2, ('Tout marquer comme lu',), 'g', 30), (3, [1065, 101, 330, 97], 'g', 30)],
       'etapes': [
         "[1] La cloche affiche le nombre de notifications non lues : note à valider, budget soumis, mouvements de trésorerie…",
         "[3] Un clic sur une notification ouvre l'élément concerné. [2] <b>Tout marquer comme lu</b> vide le compteur.",
         "La <b>messagerie</b> (icône à bulles, à gauche de la cloche) ouvre le fil général, les groupes et les messages privés.",
       ]},
    ],
    'apres': [VIREMENTS],
  },
]

CIRCUIT = CIRCUIT_NOTE

NON_CAPTURE = [
    NON_CAPTURE_PANNEAUX,
    ("Fiche d'une note à valider (Valider, Rejeter, Priorité, Observation)",
     "aucune note n'attendait la décision du DA au moment des captures : les actions sont décrites d'après l'écran de la note."),
    ("Approbation d'un budget (Approuver / Rejeter)",
     "le seul budget (projet Kasompo) est déjà en exécution : les boutons n'apparaissent que sur un budget soumis."),
    ("Approbation d'un recul de verrou ou d'une clôture d'exercice", "aucune demande du DFIN en attente."),
    ("Comptabilité analytique et régularisations", "écrans de consultation sans données pour l'exercice ; décrits en une phrase."),
]
