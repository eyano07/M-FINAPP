"""Tutoriel du Directeur financier (DFIN). Captures : MBSC_MDP='…' python capturer.py contenu_dfin <identifiant DFIN>"""
from commun import section_analyse_ventes, VIREMENTS, CIRCUIT_NOTE, NON_CAPTURE_PANNEAUX, NOTIFS, PIED, TUILE_TVA, menu, panneaux_etat

META = {
    'titre_html': 'Tutoriel DFIN M-FINAPP',
    'titre_couv': 'Le DFIN<br>dans M-FINAPP',
    'sous_titre': "Tutoriel illustré pour le Directeur financier : vérification des notes de frais, budgets, pièces comptables, "
                  "états financiers, TVA, provisions, clôture et charges des notes de frais.",
    'pied': PIED,
    'pied_page': 'Tutoriel DFIN',
    'compte': "Les captures ont été prises avec le compte du DFIN (rôle DFIN).",
    'fichier': 'Tutoriel_DFIN_M-FINAPP.pdf',
}

CAPTURES = [
    {'nom': 'x01_tableau_bord', 'url': '/dashboard', 'attente': 8000},
    {'nom': 'x02_notes', 'url': '/notes-frais'},
    {'nom': 'x03_budgets', 'url': '/budgets'},
    {'nom': 'x04_projets_a_budgeter', 'url': '/budgets/projets'},
    {'nom': 'x05_simulations', 'url': '/budgets/simulations'},
    {'nom': 'x06_budget', 'url': '/budgets/16', 'attente': 7000},
    {'nom': 'x07_pieces', 'url': '/comptabilite/pieces'},
    {'nom': 'x08_grand_livre', 'url': '/comptabilite/grand-livre'},
    {'nom': 'x09_balance', 'url': '/comptabilite/balance-verification'},
    {'nom': 'x10_resultat', 'url': '/comptabilite/compte-resultat'},
    {'nom': 'x11_bilan', 'url': '/comptabilite/bilan'},
    {'nom': 'x12_etats_financiers', 'url': '/comptabilite/etats-financiers'},
    {'nom': 'x14_tva', 'url': '/comptabilite/tva'},
    {'nom': 'x15_cloture', 'url': '/comptabilite/cloture', 'hauteur': 1000},
    {'nom': 'x16_provisions', 'url': '/comptabilite/provisions'},
    {'nom': 'x17_plan_comptable', 'url': '/admin/plan-comptable'},
    {'nom': 'x18_journal_caisse', 'url': '/caisse/journal'},
    {'nom': 'x19_notifications', 'url': '/dashboard', 'actions': [('bouton', 'Notifications')]},
    {'nom': 'x20_analyse_ventes', 'url': '/ventes/analyses', 'attente': 8000},
    {'nom': 'x21_charges', 'url': '/admin/charges'},
    {'nom': 'x22_nouvelle_charge', 'url': '/admin/charges', 'actions': [('bouton', 'Nouvelle charge'), ('attendre', 1500)]},
]

ETROITES = set()
EXERCICE = [1083, 15, 150, 28]
BARRE = [1245, 8, 191, 44]

SECTIONS = [
  {
    'id': 'reperes', 'titre': 'Se repérer : le tableau de bord du DFIN',
    'but': "Le tableau de bord résume la trésorerie, les notes qui attendent votre vérification, le résultat net, le solde de TVA, "
           "l'exécution du budget et les impôts et cotisations sur salaires à payer à l'État (IPR, INSS, INPP et ONEM). Le DFIN dispose en plus de la rubrique Comptabilité complète et d'un sélecteur d'exercice dans la barre du haut.",
    'figures': [
      {'id': 'f01', 'img': 'x01_tableau_bord', 'legende': 'Tableau de bord',
       'marques': [(1, menu(234), 'd', 50), (2, menu(316), 'd', 50), (3, menu(357), 'd', 50), (4, menu(475), 'd', 50),
                   (5, ('À traiter par vous',), 'g', 40), (6, ('Solde net de TVA',), 'g', 40), (7, EXERCICE, 'b', 60), (8, BARRE, 'b', 40)],
       'etapes': [
         "Le menu : [1] <b>Notes de frais</b>, [2] <b>Trésorerie</b>, [3] <b>Budgets</b> et [4] la rubrique <b>Comptabilité</b> (plan comptable, pièces, grand livre et journaux, balance et états financiers, provisions, TVA, régularisations et clôture, éditions).",
         "[5] <b>À traiter par vous</b> : les notes soumises qui attendent votre vérification, et celles validées par le DA à transmettre à la trésorerie.",
         "Dessous, le résultat net. Sous la trésorerie, [6] " + TUILE_TVA,
         "[7] Le <b>sélecteur d'exercice</b> : les états comptables portent sur l'exercice choisi.",
         "[8] Affichage clair ou nuit, aide, messagerie, notifications et votre compte.",
       ]},
    ],
    'apres': panneaux_etat(lien_paie=True),
  },
  {
    'id': 'notes', 'titre': 'Vérifier les notes de frais',
    'but': "Le DFIN est le premier contrôleur des notes de frais : il vérifie l'imputation, la corrige au besoin, puis transmet "
           "à la trésorerie les notes validées par le DA.",
    'figures': [
      {'id': 'f02', 'img': 'x02_notes', 'recadrage': (0, 0, 1440, 560), 'legende': 'Notes de frais',
       'marques': [(1, ('Soumise',), 'h', 35), (2, ('Validée DA',), 'h', 35), (3, ('Rejetée',), 'h', 35), (4, ('Toute période',), 'b', 50),
                   (5, ("Rechercher une note par un compte imputé sur l'une de s",), 'b', 40)],
       'etapes': [
         "[1] Le filtre <b>Soumise</b> affiche les notes à vérifier ; [2] <b>Validée DA</b>, celles à transmettre à la trésorerie ; [3] <b>Rejetée</b>, celles que le DA vous a renvoyées.",
         "[4] <b>Toute période</b> lève le filtre de dates ; [5] la recherche par compte imputé retrouve toutes les notes d'un compte. Cliquez sur une note pour l'ouvrir.",
       ]},
    ],
    'apres': [
      "<b>Sur la fiche d'une note soumise</b>, vous pouvez :",
      "• corriger le <b>libellé</b> de la note, le <b>compte d'imputation</b> de chaque ligne (bouton « Modifier les comptes ») et le <b>service budgétaire</b> ;",
      "• lire les pièces jointes et <b>ajouter une observation</b> ;",
      "• cliquer sur <b>Vérifier (DFIN)</b> : la note part chez le DA ; ou la <b>rejeter</b> en motivant. Une note « hors budget » arrive avec cette mention : vérifiez sa justification, la décision finale revient au DA.",
      "<b>Une fois la note validée par le DA</b>, elle revient chez vous : <b>Transmettre à la trésorerie</b> l'envoie au caissier pour paiement. Une note rejetée par le DA revient aussi chez vous, pour correction ou <b>Annuler la note</b>.",
      "Vous ne payez pas les notes (c'est le caissier) et la validation finale appartient au DA. Tout cela se fait aussi depuis l'application Android.",
    ],
  },
  {
    'id': 'budgets', 'titre': 'Budgets : élaborer, vérifier, exécuter',
    'but': "Le DFIN élabore les budgets (ou vérifie ceux du comptable), les soumet au DA, puis les met en exécution une fois "
           "approuvés. Il crée aussi les budgets des projets de la logistique.",
    'figures': [
      {'id': 'f03', 'img': 'x03_budgets', 'recadrage': (0, 0, 1440, 660), 'legende': 'Budgets',
       'marques': [(1, ('Budgets',), 'b', 30), (2, ('Simulations',), 'b', 30), (3, ('Projets à budgéter',), 'b', 30),
                   (4, ('Nouveau budget',), 'd', 50), (5, [280, 317, 1136, 108], 'b', 25), (6, [280, 445, 420, 215], 'd', 60)],
       'etapes': [
         "Les onglets : [1] budgets, budget consolidé, [2] <b>simulations</b>, [3] <b>projets à budgéter</b> et services budgétaires.",
         "[4] <b>Nouveau budget</b> : choisissez la période (exercice, semestre, trimestre ou mois), saisissez les lignes par compte et par mois, réparties au besoin par service, puis <b>Soumettre au DA</b>.",
         "[5] L'alerte rappelle qu'aucun budget principal n'est en exécution pour le mois : les notes sont alors « hors budget ».",
         "[6] Chaque budget avec son statut. Ouvrez-le pour agir selon son étape : <b>Vérifier et transmettre au DA</b> ou <b>Rejeter</b> un budget du comptable ; <b>Mettre en exécution</b> un budget approuvé par le DA.",
       ]},
      {'id': 'f04', 'img': 'x04_projets_a_budgeter', 'recadrage': (0, 0, 1440, 580), 'legende': 'Budgets › Projets à budgéter',
       'marques': [(1, [280, 211, 1136, 170], 'g', 0), (2, [280, 393, 1136, 135], 'g', 0)],
       'etapes': [
         "[1] <b>À budgéter</b> : les listes de besoins envoyées par la logistique. Pour chacune, créez un sous-compte « Projet … » par besoin, puis le <b>budget secondaire</b> du projet, aussitôt soumis : vous le vérifiez, le DA l'approuve, vous le mettez en exécution. Vous pouvez aussi <b>Retourner</b> le projet à la logistique avec un motif.",
         "[2] <b>Déjà traités</b> : les projets budgétés, avec leur budget.",
       ]},
      {'id': 'f05', 'img': 'x05_simulations', 'recadrage': (0, 0, 1440, 640), 'legende': 'Budgets › Simulations',
       'marques': [(1, [280, 236, 1136, 92], 'b', 25)],
       'etapes': [
         "[1] Une <b>simulation</b> est une copie en brouillon d'un budget envoyé au DA : elle ne suit pas le circuit. Une fois au point, mettez à jour le budget envoyé : ses lignes sont remplacées et il reste à approuver par le DA.",
       ]},
      {'id': 'f06', 'img': 'x06_budget', 'recadrage': (0, 0, 1440, 900), 'legende': "Fiche d'un budget",
       'marques': [(1, ('En exécution',), 'b', 40), (2, ('Réviser',), 'd', 50), (3, ('Imprimer',), 'b', 40), (4, [280, 697, 1136, 128], 'h', 20)],
       'etapes': [
         "[1] Le statut du budget ; selon l'étape, les boutons <b>Soumettre</b>, <b>Vérifier et transmettre au DA</b>, <b>Rejeter</b> ou <b>Mettre en exécution</b> apparaissent ici.",
         "[2] <b>Réviser</b> un budget en exécution : la révision repasse par le DA. [3] Imprimer ou enregistrer en PDF.",
         "[4] Les modifications faites depuis la soumission, ligne par ligne. Plus bas : synthèses, graphiques et budget détaillé (prévu, réalisé, engagé, disponible, taux).",
       ]},
    ],
  },
  {
    'id': 'pieces', 'titre': 'Pièces comptables',
    'but': "Le DFIN relit les pièces saisies en brouillon par le comptable et les comptabilise : celui qui saisit une pièce ne la "
           "comptabilise pas lui-même. Les encaissements et décaissements passent par les notes de frais.",
    'figures': [
      {'id': 'f07', 'img': 'x07_pieces', 'recadrage': (0, 0, 1440, 640), 'legende': 'Comptabilité › Pièces comptables',
       'marques': [(1, ('Référence de la pièce',), 'b', 30), (2, ('COMPTABILISEE',), 'b', 30), (3, ('[mdi-calendar-start-outline]',), 'g', 40)],
       'etapes': [
         "[1] Retrouvez une pièce par sa référence (ex. PC-2026-000093, ou simplement 93).",
         "Chaque ligne donne la date, le journal, le libellé, [2] le <b>statut</b>, qui a saisi et validé, le débit et le crédit. Sur une pièce en <b>brouillon</b>, le bouton <b>Comptabiliser</b> l'enregistre définitivement.",
         "Une pièce annulée par le comptable peut être <b>restaurée</b> par vous. [3] L'icône calendrier marque une pièce comme <b>solde d'ouverture</b> (ou retire ce marqueur), sans changer ses montants ; un motif est demandé.",
       ]},
    ],
  },
  {
    'id': 'etats', 'titre': 'Grand livre, balance et états financiers',
    'but': "Le DFIN consulte et exporte les livres et les états de synthèse SYSCOHADA : grand livre, livre-journal, balance, "
           "compte de résultat, bilan et liasse complète.",
    'figures': [
      {'id': 'f08', 'img': 'x08_grand_livre', 'recadrage': (0, 0, 1440, 360), 'legende': 'Grand livre et journaux › GL par compte',
       'marques': [(1, ('GL par compte',), 'b', 30), (2, ('Livre-journal',), 'b', 30), (3, [305, 261, 345, 48], 'b', 30), (4, ('Consulter',), 'b', 30)],
       'etapes': [
         "Trois onglets : [1] le <b>grand livre par compte</b>, [2] le <b>livre-journal</b> et le journal des comptes.",
         "[3] Choisissez le compte et la période, puis [4] <b>Consulter</b> : report à nouveau et solde progressif. Le report à nouveau est le solde du compte au début de la période, reprise des à-nouveaux comprise (pièce « solde d'ouverture » du premier jour de l'exercice), comme la colonne « Soldes d'ouverture » de la balance ; les lignes ne montrent que les mouvements de la période.",
       ]},
      {'id': 'f09', 'img': 'x09_balance', 'recadrage': (0, 0, 1440, 640), 'legende': 'Balance et états financiers › Balance de vérification',
       'marques': [(1, ('Balance de vérification',), 'b', 30), (2, ('Compte de résultat',), 'b', 30), (3, ('Bilan',), 'b', 30),
                   (4, ('États financiers',), 'b', 30), (5, ('Actualiser',), 'b', 30), (6, [280, 350, 1136, 60], 'b', 25), (7, ('États financiers (Excel)',), 'b', 40)],
       'etapes': [
         "Les onglets : [1] <b>balance de vérification</b>, [2] <b>compte de résultat</b>, [3] <b>bilan</b>, [4] <b>états financiers</b> (liasse) et comptabilité analytique.",
         "Choisissez la période, puis [5] <b>Actualiser</b>. [6] Le bandeau confirme que la balance est équilibrée (débit = crédit).",
         "[7] Exportez les états financiers en Excel, ou en PDF.",
       ]},
      {'id': 'f12', 'img': 'x12_etats_financiers', 'recadrage': (0, 0, 1440, 560), 'legende': 'États financiers (liasse)',
       'marques': [(1, ('Classeur Excel',), 'b', 40), (2, ('PDF',), 'b', 40), (3, ('Imprimer la liasse',), 'b', 40), (4, ('Actualiser',), 'b', 30)],
       'etapes': [
         "La liasse complète (bilan, compte de résultat et balance) en un seul document : choisissez la période et [4] <b>Actualiser</b>.",
         "[1] Classeur Excel, [2] PDF ou [3] <b>Imprimer la liasse</b>.",
       ]},
    ],
  },
  {
    'id': 'tva', 'titre': 'TVA et provisions',
    'but': "Le suivi de la TVA collectée et récupérable, et la constitution, le suivi et la reprise des provisions.",
    'figures': [
      {'id': 'f14', 'img': 'x14_tva', 'recadrage': (0, 0, 1440, 780), 'legende': 'Comptabilité › Gestion TVA',
       'marques': [(1, [280, 172, 1136, 84], 'b', 25), (2, ('Actualiser',), 'b', 30), (3, ('Tout',), 'b', 40), (4, ('Arrêter la TVA',), 'b', 40)],
       'etapes': [
         "[1] Le rappel du régime : ici l'entreprise est déclarée non assujettie, l'écran ne sert qu'à arrêter d'éventuels montants enregistrés auparavant.",
         "Choisissez la période et [2] <b>Actualiser</b> : TVA collectée (443x), TVA récupérable (445x) et solde net. [3] Filtrez le détail des écritures.",
         "[4] <b>Arrêter la TVA</b> de la période.",
       ]},
      {'id': 'f16', 'img': 'x16_provisions', 'recadrage': (0, 0, 1440, 460), 'legende': 'Comptabilité › Provisions',
       'marques': [(1, ('Constituer une provision',), 'b', 40)],
       'etapes': [
         "[1] <b>Constituer une provision</b> pour risques et charges ou une dépréciation. Le tableau suit pour chacune le constitué, le repris et le restant ; une provision se reprend depuis sa ligne.",
       ]},
    ],
  },
  {
    'id': 'cloture', 'titre': 'Verrou de période et clôture',
    'but': "Le DFIN verrouille les périodes arrêtées et demande la clôture de l'exercice ; le DA ou le DG approuve.",
    'figures': [
      {'id': 'f15', 'img': 'x15_cloture', 'recadrage': (0, 0, 1440, 760), 'legende': 'Régularisations et clôture › Clôture',
       'marques': [(1, ("Verrouiller jusqu'au (inclus)",), 'g', 30), (2, ('Motif (facultatif)',), 'g', 30), (3, ('Avancer le verrou',), 'd', 40),
                   (4, ('Exercice clos au',), 'b', 30), (5, ('Vérifier les contrôles',), 'd', 40), (6, ('Régularisations',), 'b', 30)],
       'etapes': [
         "<b>Verrou de période</b> : [1] la date jusqu'à laquelle plus aucune écriture ne peut être créée, comptabilisée ou extournée, [2] un motif, puis [3] <b>Avancer le verrou</b>. Reculer le verrou demande l'approbation du DA ou du DG.",
         "<b>Clôture de l'exercice</b> : [4] la date de fin d'exercice, puis [5] <b>Vérifier les contrôles</b>. Votre demande de clôture part chez le DA ou le DG ; à leur approbation, l'application réévalue les soldes en devise, solde les classes 6, 7 et 8 vers le résultat, pose le verrou définitif et archive les livres.",
         "[6] L'onglet <b>Régularisations</b> rattache charges et produits à leur exercice ; l'extourne est passée automatiquement au premier jour de l'exercice suivant.",
       ]},
    ],
  },
  {
    'id': 'plan', 'titre': 'Plan comptable',
    'but': "Le référentiel SYSCOHADA des comptes, consultable et complétable.",
    'figures': [
      {'id': 'f17', 'img': 'x17_plan_comptable', 'recadrage': (0, 0, 1440, 560), 'legende': 'Comptabilité › Plan comptable',
       'marques': [(1, ('Numéro ou libellé…',), 'b', 40), (2, ('Tous types',), 'b', 60), (3, ('Toutes classes',), 'b', 40), (4, ('Ajouter un compte',), 'b', 40)],
       'etapes': [
         "[1] Recherchez un compte par numéro ou libellé ; filtrez par [2] type (actif, passif, charge, produit) et par [3] classe.",
         "[4] <b>Ajouter un compte</b> : un sous-compte se rattache à son compte parent.",
       ]},
    ],
  },
  {
    'id': 'charges', 'titre': 'Charges des notes de frais',
    'but': "Le DFIN (ou l'administrateur) prépare la liste des charges courantes : chacune porte un nom parlant et est reliée à un "
           "compte de charge, ou à un sous-compte créé pour elle. Le comptable choisit ensuite la charge par son nom dans la note "
           "de frais, sans connaître les comptes.",
    'figures': [
      {'id': 'f21', 'img': 'x21_charges', 'recadrage': (0, 0, 1440, 520), 'legende': 'Configuration › Charges des notes de frais',
       'marques': [(1, ('Nouvelle charge',), 'b', 40)],
       'etapes': [
         "[1] <b>Nouvelle charge</b> ouvre la saisie (ci-dessous). Le tableau liste les charges avec leur compte et leur état ; <b>Modifier</b> et <b>Retirer</b> sont sur chaque ligne.",
       ]},
      {'id': 'f22', 'img': 'x22_nouvelle_charge', 'recadrage': (340, 100, 1100, 800), 'legende': 'Fenêtre « Nouvelle charge »',
       'marques': [(1, ('Nom de la charge *',), 'g', 30), (2, ('Compte de charge *',), 'g', 30),
                   (3, ('Créer un sous-compte dédié, au nom de la charge, sous ce compte',), 'g', 30),
                   (4, ('Description (facultatif)',), 'g', 30), (5, ('Proposée dans les notes de frais',), 'g', 30)],
       'etapes': [
         "[1] Le <b>nom</b> que verra le comptable (ex. « Carburant groupe électrogène ») et [2] le <b>compte de charge</b> (un compte admis en décaissement).",
         "[3] Cochez <b>Créer un sous-compte dédié</b> pour suivre la charge à part : l'application crée sous le compte choisi un sous-compte au nom de la charge.",
         "[4] Une description facultative et [5] l'interrupteur <b>Proposée dans les notes de frais</b> pour l'afficher ou la masquer sans la supprimer.",
       ]},
    ],
    'apres': [
      "Dans la fenêtre « Nouvelle note de frais », chaque dépense propose alors un champ <b>Charge</b> : le comptable choisit la charge, le compte se remplit. Vous gardez la main pour corriger le compte à la vérification de la note.",
    ],
  },
  section_analyse_ventes('x20_analyse_ventes', 'f20'),
  {
    'id': 'notifications', 'titre': 'Trésorerie et notifications',
    'but': "Le DFIN consulte les journaux de caisse et de banque ; les notifications le préviennent des notes à vérifier, des projets "
           "à budgéter et des mouvements de trésorerie.",
    'figures': [
      {'id': 'f18', 'img': 'x18_journal_caisse', 'recadrage': (0, 0, 1440, 640), 'legende': 'Trésorerie › Journal de caisse',
       'marques': [(1, ('Rapport du jour',), 'b', 40), (2, ('Du',), 'b', 40), (3, [281, 570, 1134, 48], 'b', 25)],
       'etapes': [
         "[1] Les rapports de caisse du jour, de la semaine ou du mois ; [2] la période. [3] Cliquez sur une pièce pour voir son détail. L'onglet Journal de banque est à côté.",
       ]},
      {'id': 'f19', 'img': 'x19_notifications', 'recadrage': (840, 0, 1440, 500), 'legende': 'Notifications',
       'marques': [(1, NOTIFS, 'g', 40), (2, ('Tout marquer comme lu',), 'g', 30), (3, [1065, 374, 330, 97], 'g', 30)],
       'etapes': [
         "[1] La cloche et le nombre de notifications non lues. [3] Par exemple, un <b>projet à budgéter</b> envoyé par la logistique : un clic l'ouvre. [2] <b>Tout marquer comme lu</b>.",
       ]},
    ],
    'apres': [
      VIREMENTS,
      "<b>Clôture de la paie.</b> Une fois ses bulletins du mois validés, la DRH clique sur <b>Demander la clôture au DFIN</b> "
      "(DRH › Bulletins de paie) : vous recevez la notification « Clôture de la paie demandée », qui ouvre le mois concerné. "
      "Tant que la demande est en attente, la DRH ne peut plus créer ni modifier de bulletin. Vous <b>clôturez la période</b> "
      "(la DRH est prévenue et crée la note de paie), ou vous cliquez sur <b>Rejeter la demande</b> en donnant un motif : "
      "la DRH est notifiée, corrige ses bulletins et redemande la clôture.",
      "<b>Comptabilisation de la paie.</b> La clôture verrouille seulement les bulletins : elle n'écrit aucune pièce. "
      "La paie est comptabilisée quand le caissier paie la note de paie (caisse, banque ou mobile money), par une pièce "
      "au journal PAIE <b>datée du jour du paiement</b> (charges de personnel, IPR, CNSS, INPP, ONEM et net à payer de "
      "chaque agent). Si la période de ce jour est déjà verrouillée, la pièce est datée du lendemain du verrou. "
      "Seuls les agents <b>conformes à la parafiscalité</b> (fiche employé) donnent lieu à IPR, CNSS, INPP et ONEM en "
      "comptabilité, au tableau de bord et dans les notes de versement ; pour un agent non conforme, la parafiscalité "
      "figure sur son bulletin à titre informatif seulement.",
    ],
  },
]

CIRCUIT = CIRCUIT_NOTE

NON_CAPTURE = [
    NON_CAPTURE_PANNEAUX,
    ("Fiche d'une note à vérifier (Vérifier, Rejeter, Modifier les comptes, Transmettre à la trésorerie)",
     "aucune note n'attendait la vérification du DFIN au moment des captures : les actions sont décrites d'après l'écran de la note."),
    ("Saisie d'un nouveau budget et vérification d'un budget du comptable",
     "aucun budget en brouillon ou à vérifier ; le seul budget est en exécution."),
    ("Comptabiliser une pièce en brouillon", "toutes les pièces existantes sont déjà comptabilisées."),
    ("Rapprochement bancaire", "le module n'est pas activé : la page renvoie au tableau de bord."),
]
