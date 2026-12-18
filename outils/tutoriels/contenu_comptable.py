"""Tutoriel du Comptable. Captures : MBSC_MDP='…' python capturer.py contenu_comptable <identifiant comptable>"""
from commun import section_analyse_ventes, VIREMENTS, CIRCUIT_NOTE, NON_CAPTURE_PANNEAUX, NOTIFS, PIED, TUILE_TVA, menu, panneaux_etat

META = {
    'titre_html': 'Tutoriel Comptable M-FINAPP',
    'titre_couv': 'Le comptable<br>dans M-FINAPP',
    'sous_titre': "Tutoriel illustré pour le comptable : notes de frais, pièces comptables, solde d'ouverture, budgets, "
                  "projets à budgéter, livres, balance, régularisations et TVA.",
    'pied': PIED,
    'pied_page': 'Tutoriel Comptable',
    'compte': "Les captures ont été prises avec le compte du comptable (rôle COMPTABLE).",
    'fichier': 'Tutoriel_Comptable_M-FINAPP.pdf',
}

CAPTURES = [
    {'nom': 'c01_tableau_bord', 'url': '/dashboard'},
    {'nom': 'c02_notes', 'url': '/notes-frais'},
    {'nom': 'c03_nouvelle_note', 'url': '/notes-frais', 'actions': [('bouton', 'Nouvelle note'), ('attendre', 2500)], 'hauteur': 1100},
    {'nom': 'c04_pieces', 'url': '/comptabilite/pieces'},
    {'nom': 'c05_nouvelle_piece', 'url': '/comptabilite/pieces/nouvelle', 'hauteur': 1000},
    {'nom': 'c06_solde_ouverture', 'url': '/comptabilite/solde-ouverture'},
    {'nom': 'c07_budgets', 'url': '/budgets'},
    {'nom': 'c08_nouveau_budget', 'url': '/budgets/nouveau', 'hauteur': 1100},
    {'nom': 'c09_projets_a_budgeter', 'url': '/budgets/projets'},
    {'nom': 'c10_livre_journal', 'url': '/comptabilite/livre-journal', 'attente': 7000},
    {'nom': 'c11_balance', 'url': '/comptabilite/balance-verification'},
    {'nom': 'c12_regularisations', 'url': '/comptabilite/regularisations'},
    {'nom': 'c13_tva', 'url': '/comptabilite/tva'},
    {'nom': 'c14_notifications', 'url': '/dashboard', 'actions': [('bouton', 'Notifications')]},
    {'nom': 'c15_analyse_ventes', 'url': '/ventes/analyses', 'attente': 8000},
]

ETROITES = set()
BARRE = [1083, 8, 353, 44]

SECTIONS = [
  {
    'id': 'reperes', 'titre': 'Se repérer : le tableau de bord du comptable',
    'but': "Le comptable tient la comptabilité SYSCOHADA et émet les notes de décaissement. Son tableau de bord résume la trésorerie, "
           "les notes dans le circuit, le résultat net, le solde de TVA, l'exécution du budget et les impôts et cotisations "
           "sur salaires à payer à l'État (IPR, INSS, INPP et ONEM).",
    'figures': [
      {'id': 'f01', 'img': 'c01_tableau_bord', 'legende': 'Tableau de bord',
       'marques': [(1, menu(234), 'd', 50), (2, menu(357), 'd', 50), (3, menu(475), 'd', 50), (4, ('Nouvelle note',), 'g', 40),
                   (5, ('Notes dans le circuit',), 'g', 40), (6, ('Solde net de TVA',), 'g', 40), (7, BARRE, 'b', 40)],
       'etapes': [
         "Le menu : [1] <b>Notes de frais</b>, [2] <b>Budgets</b> et [3] la rubrique <b>Comptabilité</b> (plan comptable, pièces, solde d'ouverture, grand livre et journaux, balance et états, provisions, TVA, régularisations et clôture, éditions).",
         "[4] <b>Nouvelle note</b> : raccourci vers les notes de frais pour en créer une.",
         "[5] <b>Notes dans le circuit</b> : vos notes en cours de validation.",
         "Dessous, le résultat net. Sous la trésorerie, [6] " + TUILE_TVA,
         "[7] Le sélecteur d'exercice, puis l'affichage clair ou nuit, l'aide, la messagerie, les notifications et votre compte.",
       ]},
    ],
    'apres': panneaux_etat(),
  },
  {
    'id': 'notes', 'titre': 'Créer une note de frais',
    'but': "Le comptable (comme le caissier) émet les notes de décaissement. La note suit ensuite le circuit DFIN → DA → caisse ; "
           "l'écriture comptable est passée au paiement.",
    'figures': [
      {'id': 'f02', 'img': 'c02_notes', 'recadrage': (0, 0, 1440, 560), 'legende': 'Notes de frais',
       'marques': [(1, ('Nouvelle note',), 'b', 40), (2, ('Brouillon',), 'h', 35), (3, ('Rejetée',), 'h', 35), (4, ('Toute période',), 'b', 50),
                   (5, ('Rechercher une note par sa référence',), 'b', 40)],
       'etapes': [
         "[1] <b>Nouvelle note</b> ouvre la fenêtre de saisie (ci-dessous).",
         "Suivez vos notes par statut : [2] <b>Brouillon</b> (pas encore soumises), soumises, vérifiées, validées, [3] <b>Rejetée</b> (à corriger), à payer, payées.",
         "[4] <b>Toute période</b> lève le filtre de dates ; [5] recherchez par référence, libellé, bénéficiaire ou compte imputé.",
       ]},
      {'id': 'f03', 'img': 'c03_nouvelle_note', 'recadrage': (340, 50, 1100, 1050), 'legende': 'Fenêtre « Nouvelle note de frais »',
       'marques': [(1, [384, 208, 440, 48], 'g', 25), (2, [836, 208, 220, 48], 'd', 25), (3, [384, 297, 672, 48], 'g', 25),
                   (4, ('Ajouter une dépense',), 'h', 30), (5, ('Montant',), 'g', 30), (6, ('Compte (optionnel)',), 'd', 25),
                   (7, ('Motif / description',), 'g', 30), (8, ('Joindre un fichier',), 'b', 35),
                   (9, ('Enregistrer en brouillon',), 'h', 30), (10, ('Créer et soumettre',), 'd', 20)],
       'etapes': [
         "[1] L'<b>objet</b> de la note (obligatoire) et [2] la <b>devise</b> (FC ou USD). [3] Le <b>bénéficiaire</b> : la personne ou l'entité payée. Une description générale est facultative.",
         "Pour chaque dépense : [5] le <b>montant</b>, [6] le <b>compte</b> d'imputation (le DFIN pourra le corriger) et [7] le <b>motif</b>. Si le DFIN a préconfiguré des charges, un champ <b>Charge</b> apparaît au-dessus du compte : choisissez la charge par son nom (ex. « Carburant groupe électrogène ») et son compte se remplit, sans avoir à connaître le plan comptable. Cochez « Achat de marchandise » pour un achat destiné au stock. [4] <b>Ajouter une dépense</b> pour une autre ligne : une note peut en regrouper plusieurs.",
         "Le montant total se calcule en bas. [8] Joignez les <b>pièces justificatives</b> (PDF ou image, 20 Mo au plus) ou prenez une photo.",
         "[9] <b>Enregistrer en brouillon</b> pour la compléter plus tard, ou [10] <b>Créer et soumettre</b> : la note part chez le DFIN. Une dépense hors budget n'est jamais bloquée : elle part avec la mention « hors budget ».",
       ]},
    ],
  },
  {
    'id': 'pieces', 'titre': 'Saisir une pièce comptable',
    'but': "Les opérations sans mouvement de trésorerie (opérations diverses, reclassements, dotations…) se saisissent en pièce "
           "comptable équilibrée. Le comptable saisit, le DFIN comptabilise.",
    'figures': [
      {'id': 'f04', 'img': 'c04_pieces', 'recadrage': (0, 0, 1440, 520), 'legende': 'Comptabilité › Pièces comptables',
       'marques': [(1, ('Nouvelle pièce',), 'b', 40), (2, ('Référence de la pièce',), 'b', 30), (3, ('COMPTABILISEE',), 'b', 30)],
       'etapes': [
         "[1] <b>Nouvelle pièce</b> ouvre la saisie (ci-dessous). [2] Retrouvez une pièce par sa référence.",
         "[3] Le <b>statut</b> : une pièce reste en brouillon jusqu'à sa comptabilisation par le DFIN. Vous seul pouvez <b>annuler</b> une pièce ; le DFIN ou l'administrateur peuvent la restaurer, et une pièce en brouillon se restaure aussi de votre côté.",
       ]},
      {'id': 'f05', 'img': 'c05_nouvelle_piece', 'recadrage': (260, 60, 1440, 980), 'legende': 'Nouvelle pièce comptable',
       'marques': [(1, [280, 172, 1136, 68], 'b', 20), (2, ('Date de la pièce',), 'b', 30), (3, ('Opérations diverses Journal',), 'b', 30),
                   (4, ('Libellé de la pièce',), 'b', 30), (5, ('Compte ligne 1',), 'g', 30), (6, ('Débit',), 'b', 30), (7, ('Crédit',), 'b', 30),
                   (8, ('Ajouter une ligne',), 'h', 30), (9, ('Pièce déséquilibrée',), 'd', 40), (10, ('Enregistrer la pièce',), 'h', 30)],
       'etapes': [
         "[1] Rappel : une pièce ne mouvemente jamais la trésorerie (classe 5) ; un encaissement ou un décaissement passe par une note de frais.",
         "[2] La <b>date</b>, [3] le <b>journal</b> (opérations diverses par défaut) et [4] le <b>libellé</b> ; un bénéficiaire facultatif. La case « Reprise des à-nouveaux » ne sert qu'aux soldes d'ouverture.",
         "Pour chaque ligne : [5] le <b>compte</b>, [6] le <b>débit</b> ou [7] le <b>crédit</b>, et un libellé de ligne. [8] <b>Ajouter une ligne</b> au besoin.",
         "[9] L'indicateur passe au vert quand débit = crédit. [10] <b>Enregistrer la pièce</b> : elle part en brouillon, à comptabiliser par le DFIN.",
       ]},
      {'id': 'f06', 'img': 'c06_solde_ouverture', 'recadrage': (0, 0, 1440, 840), 'legende': "Comptabilité › Solde d'ouverture",
       'marques': [(1, [280, 172, 1136, 132], 'b', 20), (2, ("Date d'ouverture",), 'b', 30), (3, [301, 501, 704, 48], 'b', 30),
                   (4, ('Débit',), 'b', 30), (5, ('Ajouter une ligne',), 'h', 30), (6, ('Enregistrer et comptabiliser',), 'd', 40)],
       'etapes': [
         "La reprise des à-nouveaux en début d'exercice, en une seule pièce équilibrée aux seuls comptes de bilan. [1] Elle est marquée « solde d'ouverture » : la balance la porte en colonnes d'ouverture, pas en mouvements de la période. Les comptes de trésorerie (classe 5) n'y figurent pas.",
         "[2] La date d'ouverture et le libellé ; pour chaque solde, [3] le compte et [4] le montant au débit ou au crédit. [5] Ajoutez autant de lignes que nécessaire.",
         "[6] <b>Enregistrer et comptabiliser</b> une fois la pièce équilibrée.",
       ]},
    ],
  },
  {
    'id': 'budgets', 'titre': 'Budgets et projets à budgéter',
    'but': "Le comptable élabore les budgets (le DFIN les vérifie, le DA les approuve) et crée le budget de chaque projet "
           "envoyé par la logistique.",
    'figures': [
      {'id': 'f07', 'img': 'c07_budgets', 'recadrage': (0, 0, 1440, 660), 'legende': 'Budgets',
       'marques': [(1, ('Nouveau budget',), 'd', 50), (2, ('Simulations',), 'b', 30), (3, ('Projets à budgéter',), 'b', 30), (4, [280, 445, 420, 215], 'd', 60)],
       'etapes': [
         "[1] <b>Nouveau budget</b> (ci-dessous). [2] Les <b>simulations</b> : un brouillon de travail d'un budget envoyé, pour l'ajuster sans toucher au circuit. [3] Les <b>projets à budgéter</b> de la logistique.",
         "[4] Chaque budget avec son statut ; ouvrez-le pour le suivre, l'imprimer ou, en brouillon, le <b>soumettre au DFIN</b>.",
       ]},
      {'id': 'f08', 'img': 'c08_nouveau_budget', 'recadrage': (260, 60, 1440, 1100), 'legende': 'Nouveau budget',
       'marques': [(1, ('Budget principal',), 'b', 30), (2, ('Intitulé du budget *',), 'b', 30), (3, ('Exercice *',), 'b', 30),
                   (4, ('Annuel (exercice entier) Période couverte *',), 'b', 30), (5, ('Proposer avec l’IA',), 'b', 30),
                   (6, ('Compte SYSCOHADA',), 'h', 30), (7, ('Montant annuel (USD)',), 'h', 30), (8, ('Parts égales',), 'h', 30),
                   (9, ('Ajouter une ligne',), 'd', 40)],
       'etapes': [
         "[1] Le <b>type</b> : budget principal (il contrôle toutes les notes qui ne relèvent pas d'un projet) ou budget secondaire d'un projet.",
         "[2] L'<b>intitulé</b>, [3] l'<b>exercice</b> et [4] la <b>période couverte</b> (exercice entier, semestre, trimestre ou mois).",
         "[5] <b>Proposer avec l'IA</b> pré-remplit les lignes à partir du réalisé ; vous pouvez aussi tout saisir vous-même.",
         "Pour chaque ligne, dans la section produits puis charges : [6] le <b>compte SYSCOHADA</b>, [7] le <b>montant annuel</b> et [8] sa <b>répartition</b> sur les mois (parts égales ou mois par mois avec l'icône calendrier). [9] <b>Ajouter une ligne</b>.",
         "Enregistrez, puis <b>soumettez au DFIN</b> : il vérifie et transmet au DA pour approbation.",
       ]},
      {'id': 'f09', 'img': 'c09_projets_a_budgeter', 'recadrage': (0, 0, 1440, 580), 'legende': 'Budgets › Projets à budgéter',
       'marques': [(1, [280, 211, 1136, 170], 'g', 0), (2, [280, 393, 1136, 135], 'g', 0)],
       'etapes': [
         "[1] <b>À budgéter</b> : les listes de besoins envoyées par la logistique. Ouvrez une liste : vous pouvez encore modifier les besoins (la logistique est prévenue), puis créer un sous-compte « Projet … » par besoin (6588 pour un achat divers, 6058 ou 21-24 pour une acquisition) et le <b>budget du projet</b>, aussitôt soumis au DFIN. Vous pouvez aussi <b>Retourner</b> le projet à la logistique avec un motif.",
         "[2] <b>Déjà traités</b> : les projets budgétés, avec leur budget.",
       ]},
    ],
  },
  {
    'id': 'livres', 'titre': 'Livres, balance et états',
    'but': "Le comptable consulte, imprime et exporte les livres et les états : grand livre par compte, livre-journal, journal des "
           "comptes, balance, compte de résultat, bilan et comptabilité analytique.",
    'figures': [
      {'id': 'f10', 'img': 'c10_livre_journal', 'recadrage': (0, 0, 1440, 640), 'legende': 'Grand livre et journaux › Livre-journal',
       'marques': [(1, ('GL par compte',), 'b', 30), (2, ('Livre-journal',), 'b', 30), (3, ('Journal des comptes',), 'b', 30),
                   (4, ('Actualiser',), 'b', 30), (5, ('Pièce (n° ou libellé)',), 'b', 30), (6, ('Compte (numéro ou intitulé)',), 'b', 30)],
       'etapes': [
         "Trois onglets : [1] le <b>grand livre par compte</b>, [2] le <b>livre-journal</b> (toutes les pièces comptabilisées, dans l'ordre) et [3] le <b>journal des comptes</b>.",
         "Choisissez la période et [4] <b>Actualiser</b> ; filtrez par [5] pièce ou [6] compte. Cliquez sur une pièce pour voir ses lignes.",
       ]},
      {'id': 'f11', 'img': 'c11_balance', 'recadrage': (0, 0, 1440, 640), 'legende': 'Balance et états financiers › Balance de vérification',
       'marques': [(1, ('Balance de vérification',), 'b', 30), (2, ('Actualiser',), 'b', 30), (3, [280, 350, 1136, 60], 'b', 25), (4, ('PDF',), 'b', 40)],
       'etapes': [
         "[1] Les onglets : balance de vérification, compte de résultat, bilan et comptabilité analytique.",
         "Choisissez la période et [2] <b>Actualiser</b>. [3] Le bandeau confirme que la balance est équilibrée (débit = crédit). [4] Export PDF.",
       ]},
    ],
  },
  {
    'id': 'fin', 'titre': "Régularisations et TVA",
    'but': "Les régularisations de fin d'exercice rattachent chaque charge et chaque produit à son exercice ; l'écran TVA suit la "
           "TVA collectée et récupérable.",
    'figures': [
      {'id': 'f12', 'img': 'c12_regularisations', 'recadrage': (0, 0, 1440, 680), 'legende': 'Régularisations et clôture › Régularisations',
       'marques': [(1, ("Charge constatée d'avance (D 476 / C charge) Type",), 'b', 30), (2, ("Date d'arrêté",), 'b', 30),
                   (3, ('Libellé (ex. loyer de janvier payé en décembre)',), 'b', 30), (4, ('Compte de charge',), 'b', 20),
                   (5, ('Montant',), 'd', 30), (6, ('Enregistrer',), 'd', 40)],
       'etapes': [
         "Nouvelle régularisation : [1] le <b>type</b> (charge constatée d'avance, charge à payer, produit constaté d'avance…), [2] la <b>date d'arrêté</b> et [3] le <b>libellé</b>.",
         "[4] Le <b>compte de charge</b> (ou de produit) et le compte de régularisation proposé (476 pour une charge constatée d'avance), puis [5] le <b>montant</b> et [6] <b>Enregistrer</b>.",
         "L'extourne est passée automatiquement au premier jour de l'exercice suivant. Le tableau du bas liste les régularisations de l'exercice choisi.",
       ]},
      {'id': 'f13', 'img': 'c13_tva', 'recadrage': (0, 0, 1440, 640), 'legende': 'Comptabilité › Gestion TVA',
       'marques': [(1, [280, 172, 1136, 84], 'b', 25), (2, ('Actualiser',), 'b', 30), (3, ('Tout',), 'b', 40)],
       'etapes': [
         "[1] Le régime de l'entreprise : ici non assujettie, l'écran ne sert qu'à arrêter d'éventuels montants enregistrés auparavant.",
         "Choisissez la période et [2] <b>Actualiser</b> : TVA collectée (443x), récupérable (445x) et solde net. [3] Filtrez le détail des écritures.",
       ]},
    ],
  },
  section_analyse_ventes('c15_analyse_ventes', 'f15'),
  {
    'id': 'notifications', 'titre': 'Notifications et messagerie',
    'but': "La cloche signale l'avancement de vos notes et de vos budgets ; la messagerie interne permet d'échanger avec les autres agents.",
    'figures': [
      {'id': 'f14', 'img': 'c14_notifications', 'recadrage': (840, 0, 1440, 590), 'legende': 'Notifications',
       'marques': [(1, NOTIFS, 'g', 40), (2, ('Tout marquer comme lu',), 'g', 30), (3, [1065, 374, 330, 195], 'g', 30)],
       'etapes': [
         "[1] La cloche et le nombre de notifications non lues. [3] Par exemple, le budget d'un projet <b>vérifié par le DFIN</b> puis <b>approuvé</b> par le DA : un clic ouvre le budget.",
         "[2] <b>Tout marquer comme lu</b>. La messagerie (icône à bulles) est juste à gauche de la cloche.",
       ]},
    ],
    'apres': [VIREMENTS],
  },
]

CIRCUIT = CIRCUIT_NOTE

NON_CAPTURE = [
    NON_CAPTURE_PANNEAUX,
    ("Fiche d'une note (soumission, réduction et retour de fonds)",
     "aucune note du comptable n'était à ces étapes au moment des captures ; la note n'a pas été créée pour la capture, pour ne rien ajouter à la comptabilité."),
    ("Création du budget d'un projet", "aucun projet en attente : la seule liste de besoins (Kasompo) est déjà budgétée."),
    ("Champ « Charge » de la note de frais",
     "aucune charge n'était encore préconfigurée par le DFIN au moment des captures : le champ n'apparaît qu'une fois la liste remplie."),
    ("Annuler ou restaurer une pièce", "ces actions modifient la comptabilité : elles sont décrites d'après l'écran."),
]
