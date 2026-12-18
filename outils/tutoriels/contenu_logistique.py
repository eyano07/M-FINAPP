"""Tutoriel de la logistique (rôles LOGISTIQUE et GEST_PATRIMOINE).
Captures : MBSC_MDP='…' python capturer.py contenu_logistique <identifiant logistique>
Les écrans de projet visent le projet d'identifiant 2 (Kasompo, PRJ-0001) : adapter PROJET si la base change.
"""
from commun import menu

PROJET = '/logistique/projets/2'
MESSAGERIE, NOTIFS, AIDE, COMPTE = [1310, 10, 40, 40], [1350, 10, 40, 40], [1270, 10, 40, 40], [1396, 13, 34, 34]

META = {
    'titre_html': 'Tutoriel Logistique M-FINAPP',
    'titre_couv': 'La logistique<br>dans M-FINAPP',
    'sous_titre': "Tutoriel illustré pour les rôles Logistique et Gestionnaire du patrimoine : catalogue, entrepôts, stock, projets, "
                  "patrimoine, transport et messagerie.",
    'pied': "Version 2.8 de l'application · captures du 3 décembre 2026, demande d'achat, biens et détail d'un article du 18 décembre 2026",
    'pied_page': 'Tutoriel logistique',
    'compte': "Les captures ont été prises avec le compte d'un agent de l'approvisionnement ayant les rôles LOGISTIQUE et "
              "GEST_PATRIMOINE ; selon vos droits, certaines entrées peuvent ne pas apparaître.",
    'fichier': 'Tutoriel_Logistique_M-FINAPP.pdf',
}

AJUSTER_AFFECTATION = 'tr:has-text("Affecté au projet") button:has-text("Ajuster")'
ANNULER_AFFECTATION = 'tr:has-text("Affecté au projet") button:has-text("Annuler")'

CAPTURES = [
    {'nom': '01_tableau_bord', 'url': '/logistique'},
    {'nom': '02_articles', 'url': '/logistique/articles'},
    {'nom': '02b_nouvel_article', 'url': '/logistique/articles', 'actions': [('bouton', 'Nouvel article')]},
    {'nom': '02c_detail_article', 'url': '/logistique/articles', 'hauteur': 1000, 'attente': 6000,
     'actions': [('css', '.table-articles tbody tr td:nth-child(2)'), ('attendre', 2500)]},
    {'nom': '04_entrepots', 'url': '/logistique/entrepots'},
    {'nom': '05_inventaires', 'url': '/logistique/inventaires'},
    {'nom': '06_fournisseurs', 'url': '/logistique/fournisseurs'},
    {'nom': '06b_nouveau_fournisseur', 'url': '/logistique/fournisseurs', 'actions': [('bouton', 'Nouveau fournisseur')]},
    {'nom': '07_etat_stock', 'url': '/logistique/stock', 'attente': 5000},
    {'nom': '07b_ajouter_stock', 'url': '/logistique/stock', 'actions': [('bouton', 'Ajouter du stock')]},
    {'nom': '09_nouveau_mouvement', 'url': '/logistique/mouvements/nouvelle'},
    {'nom': '10_grand_livre_stock', 'url': '/logistique/stock/grand-livre'},
    {'nom': '11_projets', 'url': '/logistique/projets'},
    {'nom': '12_stock_projets', 'url': '/logistique/projets/a-affecter'},
    {'nom': '13_projet_stock', 'url': PROJET, 'hauteur': 1100, 'attente': 4000},
    {'nom': '14_ajuster_fiche', 'url': PROJET, 'actions': [('bouton', 'Ajuster')]},
    {'nom': '15_retour_stock', 'url': PROJET, 'actions': [('bouton', 'Retour')]},
    {'nom': '17_ajuster_affectation', 'url': PROJET, 'actions': [('css', AJUSTER_AFFECTATION)]},
    {'nom': '18_annuler_affectation', 'url': PROJET, 'actions': [('css', ANNULER_AFFECTATION)]},
    {'nom': '19_projet_besoins', 'url': PROJET, 'hauteur': 1100, 'actions': [('onglet', 'Besoins')]},
    {'nom': '20_projet_acquisitions', 'url': PROJET, 'hauteur': 1100, 'actions': [('onglet', 'Acquisitions')]},
    {'nom': '21_projet_depenses', 'url': PROJET, 'hauteur': 1100, 'actions': [('onglet', 'Dépenses')]},
    {'nom': '30_immobilisations', 'url': '/patrimoine/immobilisations'},
    {'nom': '31_biens', 'url': '/patrimoine/inventaire', 'hauteur': 1000, 'attente': 8000},
    {'nom': '31b_detail_bien', 'url': '/patrimoine/inventaire', 'hauteur': 1000, 'actions': [('texte', 'Salon'), ('attendre', 2500)]},
    {'nom': '32_fiche_bien', 'url': '/patrimoine/bien'},
    {'nom': '33b_nouvel_emplacement', 'url': '/patrimoine/emplacements', 'actions': [('bouton', 'Emplacement')]},
    {'nom': '34_amortissements', 'url': '/patrimoine/amortissements'},
    {'nom': '35b_nouveau_consommable', 'url': '/patrimoine/consommables', 'actions': [('bouton', 'Nouveau consommable')]},
    {'nom': '36_sorties_consommables', 'url': '/patrimoine/sorties-consommables'},
    {'nom': '37_inventaire_patrimoine', 'url': '/patrimoine/inventaires'},
    {'nom': '40b_nouveau_vehicule', 'url': '/transport/vehicules', 'actions': [('bouton', 'Nouveau véhicule')]},
    {'nom': '41b_nouveau_trajet', 'url': '/transport/trajets', 'actions': [('bouton', 'Nouveau trajet')]},
    {'nom': '42b_nouvelle_depense', 'url': '/transport/depenses', 'actions': [('bouton', 'Nouvelle dépense')]},
    {'nom': '50_notes_frais', 'url': '/notes-frais'},
    {'nom': '60_messagerie', 'url': '/messagerie', 'attente': 5000},
    {'nom': '61_notifications', 'url': '/logistique', 'actions': [('bouton', 'Notifications')]},
]

ETROITES = {'f06b', 'f07b', 'f14', 'f15', 'f17', 'f18', 'f32', 'f35', 'f40', 'f41', 'f42', 'f61'}

SECTIONS = [
  {
    'id': 'reperes', 'titre': 'Se repérer dans M-FINAPP',
    'but': "À la connexion, un compte de la logistique arrive sur son propre tableau de bord. Le menu de gauche "
           "regroupe les rubriques Logistique, Patrimoine et Transport ; la barre du haut donne accès à la messagerie, "
           "aux notifications, à l'aide et au profil.",
    'figures': [
      {'id': 'f01', 'img': '01_tableau_bord', 'recadrage': (0, 0, 1440, 900), 'legende': 'Tableau de bord de la logistique',
       'marques': [(1, menu(295), 'd', 60), (2, menu(539), 'd', 60), (3, [1206, 96, 200, 36], 'g', 60),
                   (4, [280, 226, 1127, 100], 'b', 50), (5, [1268, 8, 166, 44], 'g', 290)],
       'etapes': [
         "[1] Le menu <b>Logistique</b> se déplie d'un clic : Tableau de bord, Articles et services, Entrepôts et inventaires, Fournisseurs, Stock et Projets. Les rubriques <b>Patrimoine</b> et <b>Transport</b> se trouvent juste en dessous.",
         "[2] <b>Projets</b> ouvre la liste des projets, leurs besoins et leur fiche de stock (voir la section Projets).",
         "[3] <b>Nouveau mouvement</b> est un raccourci vers la saisie d'une entrée, d'une sortie ou d'un transfert de stock.",
         "[4] Les indicateurs donnent en temps réel la valeur du stock, le nombre d'articles et d'entrepôts actifs, les articles sous le seuil et les mouvements à valider. Plus bas, les graphiques détaillent le stock par entrepôt et les mouvements par statut et par type.",
         "[5] En haut à droite, de gauche à droite : l'<b>aide</b> adaptée à votre rôle, la <b>messagerie interne</b>, les <b>notifications</b> (la pastille rouge compte les nouvelles) et votre <b>compte</b> (profil, mot de passe, déconnexion). Juste avant, le soleil bascule entre l'affichage clair et nuit, et le taux du jour est rappelé.",
       ]},
    ],
  },
  {
    'id': 'catalogue', 'titre': 'Articles et services',
    'but': "Le catalogue liste les articles stockés (avec unité, prix et entrepôt par défaut) et les services vendus "
           "sans stock. Un article doit exister avant toute entrée en stock.",
    'figures': [
      {'id': 'f02', 'img': '02_articles', 'recadrage': (0, 0, 1440, 520), 'legende': 'Logistique › Articles et services › Articles',
       'marques': [(1, ('Articles',), 'b', 50), (2, ('Services',), 'b', 50), (3, ('Nouvel article',), 'g', 60),
                   (4, ('Rechercher (code, libellé)',), 'b', 60), (5, ('Tous statuts Statut',), 'b', 60)],
       'etapes': [
         "Les onglets [1] <b>Articles</b> et [2] <b>Services</b> passent d'une liste à l'autre.",
         "[4] Recherchez par code ou libellé ; [5] filtrez les articles actifs ou archivés.",
         "[3] <b>Nouvel article</b> ouvre la fiche de création (ci-dessous).",
       ]},
      {'id': 'f02c', 'img': '02c_detail_article', 'recadrage': (300, 90, 1140, 910), 'legende': "Articles › détail d'un article",
       'marques': [(1, [343, 433, 754, 384], 'g', 25), (2, [333, 848, 92, 34], 'd', 30)],
       'etapes': [
         "Un clic sur une ligne de la liste ouvre le <b>détail de l'article</b> : unité, catégorie, entrepôt, fournisseur habituel, prix de vente et d'achat, stock minimum, quantité en stock et valeur du stock.",
         "[1] Les <b>comptes de l'article</b> : vente (crédité à la vente), achat (débité au paiement d'un achat), stock (entrées et sorties au coût moyen), variation de stock (coût des marchandises vendues) et, pour un article soumis, la TVA collectée (4431) et la TVA récupérable (4452).",
         "[2] <b>Modifier</b> ouvre la fiche de l'article.",
       ]},
      {'id': 'f02b', 'img': '02b_nouvel_article', 'legende': 'Fiche « Nouvel article »',
       'marques': [(1, [460, 159, 501, 48], 'g', 60), (2, ('Libellé *',), 'g', 60), (3, ('Unité de mesure',), 'g', 60),
                   (4, ('MAG-CONS — Magasin des consommables Entrepôt',), 'g', 60), (5, ('Fournisseur (facultatif)',), 'g', 60),
                   (6, ("Prix d'achat HT (USD)",), 'g', 60), (7, ('Prix de vente HT (USD)',), 'g', 60), (8, ('Enregistrer',), 'd', 60)],
       'etapes': [
         "[1] Le <b>code</b> est généré automatiquement à l'enregistrement : laissez-le vide.",
         "[2] Saisissez le <b>libellé</b> (obligatoire) et [3] l'<b>unité de mesure</b> (sac, pièce, litre…).",
         "[4] Choisissez l'<b>entrepôt</b> par défaut et, si vous le connaissez, [5] le <b>fournisseur</b> habituel.",
         "[6] Indiquez le <b>prix d'achat HT</b> et [7] le <b>prix de vente HT</b> en dollars.",
         "[8] <b>Enregistrer</b>. La quantité ne se saisit pas ici : elle entre par « Ajouter du stock » (section Stock).",
       ]},
    ],
  },
  {
    'id': 'entrepots', 'titre': 'Entrepôts et inventaires',
    'but': "Les entrepôts sont les lieux de stockage. L'inventaire des entrepôts compare le stock compté au stock "
           "théorique et enregistre les écarts.",
    'figures': [
      {'id': 'f04', 'img': '04_entrepots', 'recadrage': (0, 0, 1440, 420), 'legende': 'Logistique › Entrepôts et inventaires › Entrepôts',
       'marques': [(1, ('Nouvel entrepôt',), 'b', 60), (2, ('[mdi-pencil]',), 'b', 50), (3, ('Inventaire des entrepôts',), 'b', 50)],
       'etapes': [
         "[1] <b>Nouvel entrepôt</b> : saisissez le nom et la localisation (le code est généré), puis Enregistrer.",
         "[2] Le crayon modifie un entrepôt existant (nom, localisation, actif ou non).",
         "[3] L'onglet <b>Inventaire des entrepôts</b> ouvre les comptages physiques.",
       ]},
      {'id': 'f05', 'img': '05_inventaires', 'recadrage': (0, 0, 1440, 560), 'legende': 'Inventaire des entrepôts',
       'marques': [(1, ('Entrepôt',), 'b', 60), (2, ('Date du comptage',), 'b', 60), (3, ('Observations',), 'b', 60), (4, ('Ouvrir',), 'b', 60)],
       'etapes': [
         "[1] Choisissez l'<b>entrepôt</b> à compter, [2] la <b>date du comptage</b> et, si besoin, [3] des <b>observations</b>.",
         "[4] <b>Ouvrir</b> crée l'inventaire, qui apparaît dans le tableau avec sa référence et son statut.",
         "Ouvrez-le pour saisir les quantités comptées : les écarts avec le stock théorique sont calculés. La validation revient à la comptabilité, et à une autre personne que celle qui a ouvert l'inventaire : chaque écart est alors passé en stock et en comptabilité au coût moyen. Le tableau garde qui a ouvert et qui a validé chaque inventaire.",
       ]},
    ],
  },
  {
    'id': 'fournisseurs', 'titre': 'Fournisseurs',
    'but': "Le répertoire des fournisseurs sert aux achats de stock, de consommables et de projets.",
    'figures': [
      {'id': 'f06', 'img': '06_fournisseurs', 'recadrage': (0, 0, 1440, 500), 'legende': 'Logistique › Fournisseurs',
       'marques': [(1, ('Nouveau fournisseur',), 'b', 60), (2, ('Rechercher (nom, contact, téléphone, NIF, RCCM, compte)',), 'b', 60),
                   (3, ('Actifs',), 'b', 60), (4, ('Actualiser',), 'b', 60)],
       'etapes': [
         "[2] Recherchez par nom, contact, téléphone, NIF, RCCM ou compte ; [3] affichez les fournisseurs actifs, archivés ou tous.",
         "[4] <b>Actualiser</b> recharge la liste ; la colonne Achats totalise ce qui a été acheté chez chacun.",
         "[1] <b>Nouveau fournisseur</b> ouvre la fiche ci-dessous.",
       ]},
      {'id': 'f06b', 'img': '06b_nouveau_fournisseur', 'recadrage': (330, 220, 1100, 760), 'legende': 'Fiche « Nouveau fournisseur »',
       'marques': [(1, ('Nom ou raison sociale *',), 'd', 45), (2, ('Personne de contact',), 'g', 30), (3, ('Téléphone',), 'd', 30),
                   (4, ("NIF (numéro d'impôt)",), 'g', 30), (5, ('RCCM',), 'd', 30), (6, ('Enregistrer',), 'h', 40)],
       'etapes': [
         "[1] Le <b>nom ou la raison sociale</b> est le seul champ obligatoire.",
         "[2] Complétez le contact, [3] le téléphone, l'e-mail et l'adresse, puis [4] le <b>NIF</b> et [5] le <b>RCCM</b> pour les pièces justificatives.",
         "[6] <b>Enregistrer</b>.",
       ]},
    ],
  },
  {
    'id': 'stock', 'titre': 'Stock : état, achats, mouvements et grand livre',
    'but': "Le stock est tenu en inventaire permanent et valorisé au coût moyen pondéré (CMP). On l'alimente par une "
           "demande d'achat ; les sorties et transferts passent par les mouvements.",
    'figures': [
      {'id': 'f07', 'img': '07_etat_stock', 'recadrage': (0, 0, 1440, 560), 'legende': 'Logistique › Stock › État du stock',
       'marques': [(1, ('État du stock',), 'b', 50), (2, ('Mouvements',), 'b', 50), (3, ('Grand livre stock',), 'b', 50),
                   (4, ('Exporter en Excel',), 'b', 60), (5, ('Imprimer en PDF',), 'b', 60), (6, ('Ajouter du stock',), 'b', 60)],
       'etapes': [
         "Trois onglets : [1] <b>État du stock</b> (quantité, CMP, valeur et seuil par article et entrepôt), [2] <b>Mouvements</b> et [3] <b>Grand livre stock</b>.",
         "[4] Exportez l'état en Excel ou [5] imprimez-le en PDF.",
         "[6] <b>Ajouter du stock</b> crée une demande d'achat (ci-dessous).",
       ]},
      {'id': 'f07b', 'img': '07b_ajouter_stock', 'recadrage': (300, 80, 1130, 870), 'legende': "« Ajouter du stock » : la demande d'achat",
       'marques': [(1, ('Fournisseur *',), 'g', 30), (2, ('USD',), 'd', 30), (3, ('MAG-CONS — Magasin des consommables Entrepôt',), 'g', 30),
                   (4, ('TVA ',), 'g', 30), (5, ('Article',), 'b', 35), (6, ('Quantité',), 'b', 35), (7, ('Prix unitaire (USD)',), 'b', 35),
                   (8, ('Ajouter à la demande',), 'g', 30), (9, ('Transport et manutention (USD)',), 'g', 30), (10, ("Envoyer la demande d'achat",), 'b', 30)],
       'etapes': [
         "[1] Choisissez le <b>fournisseur</b> et [2] la devise (USD ou FC).",
         "[3] Choisissez l'<b>entrepôt</b> qui reçoit, puis pour chaque article : [5] l'<b>article</b>, [6] la <b>quantité</b>, [7] le <b>prix unitaire</b> hors taxe, et [8] <b>Ajouter à la demande</b>. Répétez pour chaque ligne.",
         "[4] La case <b>TVA</b> (au taux défini dans les paramètres, ici 16 %) indique si l'article est soumis à la TVA ; elle est pré-cochée d'après la fiche de l'article. Chaque ligne de la demande garde sa case, modifiable, et le bas de la fenêtre détaille Articles (HT), TVA et Total. La TVA payée au fournisseur est comptabilisée comme TVA récupérable. Sur la note de frais, chaque ligne avec TVA affiche le <b>TTC</b> en grand, avec le HT et la TVA en pastilles dessous. La case n'apparaît pas si l'entreprise n'est pas assujettie à la TVA.",
         "[9] Ajoutez s'il y a lieu le <b>transport et la manutention</b>, et une description.",
         "[10] <b>Envoyer la demande d'achat</b> : une note de frais d'achat est créée et envoyée au DFIN. Le stock n'augmente qu'au <b>paiement de la note par la caisse</b>.",
       ]},
      {'id': 'f09', 'img': '09_nouveau_mouvement', 'recadrage': (260, 60, 1440, 840), 'legende': 'Nouveau mouvement de stock (Stock › Mouvements › Nouveau mouvement)',
       'marques': [(1, ('Entrée Type',), 'b', 50), (2, ('Date',), 'b', 50), (3, ('Libellé',), 'b', 50),
                   (4, ('Ajouter une ligne',), 'h', 40), (5, ('Article 1',), 'g', 25), (6, ('Cible',), 'g', 25), (7, ('Quantité',), 'g', 25),
                   (8, ('Coût unitaire',), 'g', 25), (9, ('Enregistrer (brouillon)',), 'h', 40)],
       'etapes': [
         "[1] Choisissez le <b>type</b> : entrée, sortie ou transfert ; [2] la <b>date</b> et [3] un <b>libellé</b> explicite.",
         "Pour chaque ligne : [5] l'<b>article</b>, [6] l'entrepôt <b>cible</b> (ou source), [7] la <b>quantité</b> et [8] le <b>coût unitaire</b> pour une entrée. [4] <b>Ajouter une ligne</b> pour un autre article.",
         "[9] <b>Enregistrer (brouillon)</b> : le mouvement reste en brouillon et compte parmi les « Mouvements à valider » du tableau de bord jusqu'à sa validation ; l'état du stock et le grand livre se mettent alors à jour.",
       ]},
      {'id': 'f10', 'img': '10_grand_livre_stock', 'recadrage': (0, 0, 1440, 480), 'legende': 'Stock › Grand livre stock',
       'marques': [(1, ('Article (tous)',), 'b', 50), (2, ('Entrepôt (tous)',), 'b', 50), (3, ('Du',), 'b', 50), (4, ('Au',), 'b', 50),
                   (5, ('Consulter',), 'b', 50), (6, ('Exporter en Excel',), 'h', 40), (7, ('Imprimer en PDF',), 'b', 50)],
       'etapes': [
         "Filtrez par [1] article et [2] entrepôt, choisissez la période [3] du… [4] au…, puis [5] <b>Consulter</b>.",
         "Chaque ligne donne l'entrée, la sortie, le solde en quantité, le CMP et la valeur du stock après le mouvement.",
         "[6] Exportez en Excel ou [7] imprimez en PDF.",
       ]},
    ],
  },
  {
    'id': 'projets', 'titre': 'Projets : besoins, stock commun et fiche de stock',
    'but': "Un projet regroupe une liste de besoins envoyée au comptable, le budget créé à partir de ces besoins et une "
           "fiche de stock propre au projet, séparée du stock global (aucune écriture comptable). Les biens payés sur les "
           "comptes « Projet — … » arrivent dans le stock commun des projets, d'où la logistique les affecte.",
    'figures': [
      {'id': 'f11', 'img': '11_projets', 'recadrage': (0, 0, 1440, 360), 'legende': 'Logistique › Projets',
       'marques': [(1, ('Nouveau projet',), 'b', 60), (2, ('Stock des projets',), 'h', 40), (3, ('Synchroniser',), 'h', 40),
                   (4, ('Excel',), 'h', 40), (5, [281, 262, 120, 56], 'b', 30), (6, ('Exécuté par le DFIN',), 'b', 30)],
       'etapes': [
         "Chaque ligne donne [5] le projet (nom et code), son statut (Brouillon, Envoyé au comptable, Retourné, Budgété, Clôturé), [6] l'étape du <b>circuit du budget</b>, le budget, le nombre de besoins, le prévu, le payé et le reste en dollars. Cliquez sur une ligne pour ouvrir le projet.",
         "[1] <b>Nouveau projet</b> : nom (obligatoire) et description, puis Créer.",
         "[2] <b>Stock des projets</b> ouvre le stock commun des projets (biens payés, pas encore affectés).",
         "[3] <b>Synchroniser</b> recalcule les projets à partir des notes payées ; [4] <b>Excel</b> exporte la liste.",
       ]},
      {'id': 'f19', 'img': '19_projet_besoins', 'recadrage': (0, 0, 1440, 700), 'legende': 'Fiche du projet — onglet Besoins',
       'marques': [(1, [280, 172, 1126, 102], 'b', 25), (2, ('Besoins',), 'b', 40), (3, [281, 400, 1125, 285], 'g', 0),
                   (4, ('Imprimer',), 'b', 30), (5, ('Clôturer',), 'b', 30)],
       'etapes': [
         "[1] Les compteurs du projet : <b>Prévu</b> (budget), <b>Engagé</b> (biens disponibles dans le stock commun), <b>Exécuté</b> (biens affectés au projet), <b>Reste</b> et <b>Valeur en stock</b>.",
         "[2] L'onglet <b>Besoins</b> liste [3] chaque besoin : désignation, nature (<i>Achat divers</i> ou <i>Acquisition</i>), unité, quantité, prix estimé (en USD, ou en FC cochés et convertis au taux du jour) et total.",
         "Tant que le projet est en brouillon, la liste est modifiable : <b>Ajouter un besoin</b>, <b>Enregistrer</b>, puis <b>Envoyer au comptable</b>. Après l'envoi, elle reste modifiable jusqu'à la création du budget (le comptable est prévenu de chaque changement). Une fois budgétée (comme ici), elle est en lecture seule : chaque besoin porte son sous-compte « Projet — … ».",
         "[4] <b>Imprimer</b> ou exporter en Excel la fiche ; [5] <b>Clôturer</b> le projet quand le chantier est terminé.",
       ]},
      {'id': 'f12', 'img': '12_stock_projets', 'recadrage': (0, 0, 1440, 460), 'legende': 'Stock des projets (stock commun)',
       'marques': [(1, [280, 172, 1126, 116], 'b', 25), (2, ('Projets',), 'b', 50)],
       'etapes': [
         "Les biens payés sur un compte « Projet — … » arrivent ici automatiquement, au paiement de la note. Tant qu'ils y sont, ils sont <b>engagés</b> au budget du projet [1].",
         "Pour chaque bien, choisissez le <b>projet</b> qui le reçoit, la <b>quantité</b>, puis <b>Affecter</b> : le bien entre dans la fiche de stock du projet et devient <b>exécuté</b> sur son budget.",
         "Un bien ne passe pas directement d'un projet à un autre : le projet qui n'en a plus besoin le retourne ici, puis on l'affecte à l'autre projet. [2] revient à la liste des projets.",
       ]},
      {'id': 'f13', 'img': '13_projet_stock', 'recadrage': (0, 0, 1440, 1000), 'legende': 'Fiche du projet — onglet Fiche de stock',
       'marques': [(1, ('Fiche de stock',), 'b', 40), (2, ('Sortie',), 'h', 60), (3, ('Ajuster',), 'h', 90), (4, ('Retour',), 'h', 60),
                   (5, ('Acquisition',), 'b', 50), (6, ('Ajuster', 5), 'g', 60), (7, ('Annuler', 0), 'b', 40)],
       'etapes': [
         "[1] La <b>fiche de stock</b> donne pour chaque besoin le prévu, les entrées (biens affectés), les sorties, le solde et sa valeur.",
         "[2] <b>Sortie</b> : constate l'utilisation d'un bien sur le chantier.",
         "[3] <b>Ajuster</b> : corrige la quantité (voir ci-dessous). [4] <b>Retour</b> : rend le bien au stock commun des projets.",
         "[5] Une <b>acquisition</b> (bien durable) n'a pas de bouton Sortie ; si elle est amortie, elle ne revient pas au stock des projets.",
         "En bas, le tableau <b>Mouvements</b> retrace chaque entrée et sortie. Sur une ligne « Affecté au projet », [6] <b>Ajuster</b> change la quantité affectée et [7] <b>Annuler</b> rend tout le bien au stock commun.",
       ]},
      {'id': 'f14', 'img': '14_ajuster_fiche', 'recadrage': (440, 230, 990, 650), 'legende': 'Ajuster une ligne de la fiche de stock',
       'marques': [(1, ('Quantité (+ ou −)',), 'g', 25), (2, ('Commentaire',), 'g', 25), (3, ('Enregistrer',), 'h', 40)],
       'etapes': [
         "[1] Saisissez l'écart : un <b>nombre positif</b> est pris dans le stock commun des projets (affecté en plus) ; un <b>nombre négatif</b> est rendu au stock commun. L'exécuté du projet suit.",
         "[2] Expliquez la raison dans le <b>commentaire</b>, puis [3] <b>Enregistrer</b>.",
       ]},
      {'id': 'f15', 'img': '15_retour_stock', 'recadrage': (440, 170, 990, 710), 'legende': 'Retour au stock des projets',
       'marques': [(1, [496, 308, 438, 116], 'g', 25), (2, ('Quantité *',), 'g', 25), (3, ('Commentaire',), 'g', 25), (4, ('Enregistrer',), 'h', 40)],
       'etapes': [
         "[1] Le bien quitte ce projet (chantier fermé, surplus) et revient dans le stock commun des projets : l'exécuté du projet diminue d'autant.",
         "[2] La <b>quantité</b> est préremplie avec tout le solde ; réduisez-la pour un retour partiel. [3] Ajoutez un commentaire, puis [4] <b>Enregistrer</b>.",
       ]},
      {'id': 'f17', 'img': '17_ajuster_affectation', 'recadrage': (440, 300, 990, 600), 'legende': 'Ajuster une affectation (depuis les mouvements)',
       'marques': [(1, ('Nouvelle quantité affectée',), 'g', 25), (2, [843, 518, 88, 40], 'h', 30)],
       'etapes': [
         "[1] Saisissez la <b>nouvelle quantité affectée</b> (pas l'écart) : plus que l'actuelle, la différence est prise dans le stock commun ; moins, elle y est rendue. Le coût unitaire reste le même.",
         "[2] <b>Ajuster</b>. Pour tout rendre, utilisez plutôt <b>Annuler</b>.",
       ]},
      {'id': 'f18', 'img': '18_annuler_affectation', 'recadrage': (440, 320, 990, 580), 'legende': 'Annuler une affectation',
       'marques': [(1, ('Annuler l’affectation',), 'b', 30)],
       'etapes': [
         "La fenêtre rappelle la quantité et le montant concernés. [1] <b>Annuler l'affectation</b> : le bien retourne au stock commun des projets, comme s'il n'avait jamais été affecté.",
       ]},
      {'id': 'f20', 'img': '20_projet_acquisitions', 'recadrage': (260, 280, 1440, 560), 'legende': 'Onglet Acquisitions',
       'marques': [(1, ('Acquisitions',), 'b', 40), (2, ('Affecter une acquisition',), 'b', 40)],
       'etapes': [
         "[1] L'onglet <b>Acquisitions</b> liste les immobilisations rattachées au projet.",
         "[2] <b>Affecter une acquisition</b> : choisissez une immobilisation sans projet dans la liste, puis Affecter.",
       ]},
      {'id': 'f21', 'img': '21_projet_depenses', 'recadrage': (260, 280, 1440, 520), 'legende': 'Onglet Dépenses',
       'marques': [(1, ('Dépenses',), 'b', 40)],
       'etapes': [
         "[1] L'onglet <b>Dépenses</b> liste les notes de frais passées sur les comptes du projet (référence, objet, statut, montant) : on y suit ce qui est engagé et payé.",
       ]},
    ],
  },
  {
    'id': 'patrimoine', 'titre': 'Patrimoine : immobilisations, biens et amortissements',
    'but': "Le patrimoine recense les biens de l'entreprise : immobilisations amortissables et petit matériel, "
           "étiquetés par code QR et rangés par emplacement.",
    'figures': [
      {'id': 'f30', 'img': '30_immobilisations', 'recadrage': (0, 0, 1440, 560), 'legende': 'Patrimoine › Immobilisations et biens › Immobilisations',
       'marques': [(1, ('Immobilisations',), 'b', 40), (2, ('Biens et étiquettes',), 'b', 40), (3, ("Fiche d'un bien (QR)",), 'b', 40),
                   (4, ('Emplacements',), 'b', 40), (5, ('Amortissements',), 'b', 40)],
       'etapes': [
         "Cinq onglets : [1] <b>Immobilisations</b> (registre : valeur brute, VNC, amortissements cumulés), [2] <b>Biens et étiquettes</b>, [3] <b>Fiche d'un bien</b>, [4] <b>Emplacements</b> et [5] <b>Amortissements</b>.",
         "Les biens entrent par une <b>note de frais d'acquisition</b> ou par l'<b>inventaire</b>. Le crayon d'une ligne modifie la fiche (date, valeur, durée).",
       ]},
      {'id': 'f31', 'img': '31_biens', 'recadrage': (0, 0, 1440, 900), 'legende': 'Biens et étiquettes',
       'marques': [(1, ('Étiquettes',), 'b', 60), (2, ('Rechercher (code, désignation, emplacement)',), 'h', 30),
                   (3, ('TOUS Emplacement',), 'h', 30), (4, ('Tous Statut',), 'h', 30),
                   (5, [1180, 560, 90, 330], 'g', 30), (6, [1290, 668, 150, 60], 'b', 30)],
       'etapes': [
         "Chaque bien relevé a son code. [2] Recherchez par code, désignation ou emplacement ; filtrez par [3] emplacement et [4] statut (À valoriser, Immobilisé, Non amortissable).",
         "[1] <b>Étiquettes</b> imprime les étiquettes à code QR des biens sélectionnés, à coller sur les biens.",
         "[5] La case <b>Amortissable</b> de chaque ligne dit si le bien aura une fiche d'amortissement. C'est une décision du <b>comptable</b> ou du <b>DFIN</b> : pour la logistique, la case est en lecture seule. Un bien non amortissable est suivi à l'inventaire, sans fiche ni écriture (« Hors immobilisations »).",
         "<b>Valoriser</b> un bien : saisissez sa valeur, sa date et joignez la facture. Un bien amortissable reçoit sa fiche d'amortissement (durée SYSCOHADA de la catégorie) et son acquisition est comptabilisée ; un bien non amortissable est enregistré sans écriture.",
         "[6] Le <b>statut</b> (À valoriser, Immobilisé, Non amortissable) ; sous un bien immobilisé, la pastille de sa <b>fiche d'amortissement</b> ouvre le registre des immobilisations.",
       ]},
      {'id': 'f31b', 'img': '31b_detail_bien', 'recadrage': (310, 20, 1130, 670), 'legende': "Biens et étiquettes › détail d'un bien",
       'marques': [(1, ('Bon état',), 'b', 40), (2, ('Enregistrer',), 'd', 25), (3, [342, 487, 144, 144], 'd', 40)],
       'etapes': [
         "Un clic sur une ligne (hors cases et boutons) ouvre le <b>détail du bien</b> : emplacement, catégorie, amortissable ou non, durée, valeur, dates, source et fiche d'amortissement.",
         "[1] L'<b>état du bien</b> (neuf, bon état, usagé, en panne, hors service…) se met à jour à tout moment par la logistique : choisissez ou saisissez l'état, puis [2] <b>Enregistrer</b>. C'est un constat, sans effet comptable.",
         "[3] Les <b>photos</b> du bien (un clic agrandit une photo). Dessous, la <b>facture</b> s'affiche dans la fenêtre ; « Gérer les photos », en bas, permet d'en ajouter ou d'en retirer.",
       ]},
      {'id': 'f32', 'img': '32_fiche_bien', 'recadrage': (400, 60, 1270, 400), 'legende': "Fiche d'un bien (QR)",
       'marques': [(1, ('Code du bien',), 'b', 30), (2, ('Chercher',), 'b', 30)],
       'etapes': [
         "Scannez le QR de l'étiquette (avec l'appareil photo du téléphone) ou [1] saisissez son code, puis [2] <b>Chercher</b> : la fiche du bien s'affiche.",
       ]},
      {'id': 'f33', 'img': '33b_nouvel_emplacement', 'recadrage': (260, 60, 1440, 660), 'legende': 'Emplacements › Nouvel emplacement',
       'marques': [(1, ('Bureau Type',), 'g', 30), (2, ('Nom *',), 'g', 30), (3, ('Description (étage, bâtiment…)',), 'g', 30),
                   (4, ('Inventaire',), 'b', 40), (5, ('Enregistrer',), 'h', 40)],
       'etapes': [
         "Le bouton <b>Emplacement</b> ouvre cette fenêtre : [1] le <b>type</b> (bureau, salle…), [2] le <b>nom</b> et [3] une description (étage, bâtiment), puis [5] Enregistrer.",
         "Les chambres et appartements de l'hôtellerie peuvent être repris d'un clic. [4] <b>Inventaire</b> mène à l'inventaire du patrimoine.",
       ]},
      {'id': 'f34', 'img': '34_amortissements', 'recadrage': (0, 0, 1440, 680), 'legende': 'Amortissements',
       'marques': [(1, ("Jusqu'au",), 'b', 40), (2, ('Comptabiliser',), 'b', 40), (3, ('Bien',), 'b', 40)],
       'etapes': [
         "[1] Choisissez la date limite et [2] <b>Comptabiliser</b> les dotations échues. Une dotation déjà passée n'est jamais repassée.",
         "[3] Choisissez un <b>bien</b> pour afficher son plan linéaire : période, dotation, cumul, valeur nette, état et pièce comptable.",
       ]},
      {'id': 'f35', 'img': '35b_nouveau_consommable', 'recadrage': (420, 95, 1010, 800), 'legende': 'Consommables › Nouveau consommable',
       'marques': [(1, ('Nom *',), 'g', 25), (2, ('Fournitures de bureau Type *',), 'g', 25), (3, ("Prix d'achat ($) * $ FC",), 'g', 25),
                   (4, ('Unité (rame, litre, pièce…)',), 'd', 25), (5, ('Seuil (stock minimum)',), 'g', 25),
                   (6, ('Facture proforma (image ou PDF)',), 'g', 25), (7, ('Enregistrer',), 'h', 40)],
       'etapes': [
         "Les consommables sont les fournitures utilisées en interne. Saisissez [1] le <b>nom</b>, [2] le <b>type</b>, [3] le <b>prix d'achat</b> (en $ ou FC), [4] l'<b>unité</b> et [5] le <b>seuil</b> d'alerte.",
         "[6] Joignez si possible la <b>facture proforma</b>. Le code et le compte de charge sont créés automatiquement. [7] Enregistrer.",
         "Le consommable entre en stock par un achat (note de frais) ou un mouvement d'entrée.",
       ]},
      {'id': 'f36', 'img': '36_sorties_consommables', 'recadrage': (0, 0, 1440, 560), 'legende': 'Sorties de consommables',
       'marques': [(1, ('Nouvelle sortie',), 'b', 50), (2, ('Du',), 'b', 40), (3, ('Rechercher (consommable, bénéficiaire, référence)',), 'b', 40)],
       'etapes': [
         "[1] <b>Nouvelle sortie</b> : choisissez le consommable et l'entrepôt, la quantité et le service qui le reçoit. La sortie est validée d'un coup et sa charge passe en comptabilité au coût moyen.",
         "[2] Filtrez par période et [3] recherchez par consommable, bénéficiaire ou référence.",
       ]},
      {'id': 'f37', 'img': '37_inventaire_patrimoine', 'recadrage': (0, 0, 1440, 420), 'legende': 'Patrimoine › Inventaire du patrimoine',
       'marques': [(1, ('Date du comptage',), 'b', 40), (2, ('Observations',), 'b', 40), (3, ('Ouvrir',), 'b', 40)],
       'etapes': [
         "[1] Choisissez la date du comptage, [2] ajoutez des observations et [3] <b>Ouvrir</b> l'inventaire.",
         "Tous les biens (immobilisés et petit matériel) sont rangés par emplacement : chacun est constaté <b>présent ou absent</b>, avec son état. Le procès-verbal validé par la comptabilité est exigé à la clôture de l'exercice.",
       ]},
    ],
  },
  {
    'id': 'transport', 'titre': 'Transport : véhicules, trajets et dépenses',
    'but': "Le module Transport suit la flotte : les véhicules, leurs déplacements et leurs dépenses (carburant, "
           "entretien, péage, assurance).",
    'figures': [
      {'id': 'f40', 'img': '40b_nouveau_vehicule', 'recadrage': (410, 140, 1000, 760), 'legende': 'Transport › Véhicules › Nouveau véhicule',
       'marques': [(1, ('Immatriculation',), 'g', 25), (2, ('Marque',), 'g', 25), (3, ('Modèle',), 'g', 25), (4, ('Type',), 'g', 25),
                   (5, ("Date d'acquisition",), 'g', 25), (6, ('Enregistrer',), 'h', 40)],
       'etapes': [
         "Dans <b>Véhicules</b>, le bouton <b>Nouveau véhicule</b> ouvre cette fiche : [1] immatriculation, [2] marque, [3] modèle, [4] type et [5] date d'acquisition, puis [6] Enregistrer.",
       ]},
      {'id': 'f41', 'img': '41b_nouveau_trajet', 'recadrage': (390, 190, 1040, 710), 'legende': 'Transport › Trajets › Nouveau trajet',
       'marques': [(1, ('Véhicule',), 'g', 25), (2, ('Origine',), 'g', 25), (3, ('Destination',), 'd', 25), (4, ('Motif du trajet (facultatif)',), 'g', 25),
                   (5, ('Départ',), 'g', 25), (6, ('Distance (km)',), 'g', 25), (7, ('PLANIFIE Statut',), 'd', 25), (8, ('Enregistrer',), 'h', 30)],
       'etapes': [
         "[1] Choisissez le <b>véhicule</b>, [2] l'<b>origine</b> et [3] la <b>destination</b>, [4] le motif (livraison, mission, achat).",
         "[5] Les dates et heures de départ et d'arrivée, [6] la distance en km et [7] le <b>statut</b> (planifié, en cours, terminé…), puis [8] Enregistrer.",
       ]},
      {'id': 'f42', 'img': '42b_nouvelle_depense', 'recadrage': (410, 190, 1000, 710), 'legende': 'Transport › Dépenses › Nouvelle dépense',
       'marques': [(1, ('Véhicule',), 'g', 25), (2, ('CARBURANT Type',), 'g', 25), (3, ('Montant (USD)',), 'g', 25), (4, ('Date',), 'g', 25),
                   (5, ('Compte de charge (défaut 611)',), 'g', 25), (6, ('Enregistrer',), 'h', 30)],
       'etapes': [
         "[1] Le <b>véhicule</b>, [2] le <b>type</b> de dépense (carburant, entretien, péage, assurance…), [3] le <b>montant</b> et [4] la <b>date</b>.",
         "[5] Le <b>compte de charge</b> (611 par défaut) sert à la comptabilisation OHADA. [6] Enregistrer.",
       ]},
    ],
  },
  {
    'id': 'notes', 'titre': 'Notes de frais',
    'but': "Le gestionnaire du patrimoine voit l'entrée « Notes de frais » dans son menu. On y suit les notes qu'on a créées "
           "et toutes les notes des projets (achats sur un compte « Projet — … »), quel qu'en soit l'auteur.",
    'figures': [
      {'id': 'f50', 'img': '50_notes_frais', 'recadrage': (0, 0, 1440, 560), 'legende': 'Notes de frais',
       'marques': [(1, ('Décaissement',), 'b', 50), (2, ('Tableau',), 'b', 50), (3, [292, 290, 906, 48], 'b', 120),
                   (4, ('Toute période',), 'b', 120), (5, ('Rechercher une note par sa référence',), 'b', 80)],
       'etapes': [
         "Le circuit d'une note est <b>DFIN → DA → Caisse</b>. Seuls le comptable et le caissier émettent une note de décaissement ; la logistique, elle, crée ses achats de stock par « Ajouter du stock ».",
         "[1] Basculez entre décaissements et encaissements ; [2] affichez en cartes ou en tableau.",
         "[3] Filtrez par statut : Brouillon, Soumise, Vérifiée DFIN, Validée DA, Rejetée, À payer, Payée, Annulée.",
         "[4] Choisissez la période et [5] recherchez par référence, libellé, bénéficiaire ou compte imputé.",
       ]},
    ],
  },
  {
    'id': 'communication', 'titre': 'Messagerie, notifications et aide',
    'but': "La messagerie interne permet d'échanger avec les autres agents ; les notifications signalent ce qui vous attend.",
    'figures': [
      {'id': 'f60', 'img': '60_messagerie', 'recadrage': (260, 60, 1440, 860), 'legende': 'Messagerie (icône bulles de la barre du haut)',
       'marques': [(1, ('Nouveau',), 'b', 40), (2, ('Rechercher une conversation',), 'b', 40), (3, ('Fil général Aucun message pour le moment',), 'd', 50),
                   (4, ('Écrire à un agent',), 'b', 40), (5, ('Mentionner un agent',), 'h', 50), (6, ('Envoyer',), 'h', 50)],
       'etapes': [
         "[3] Le <b>fil général</b> est visible par tous les agents. Les groupes et les messages privés sont listés en dessous.",
         "[1] <b>Nouveau</b> ou [4] <b>Écrire à un agent</b> ouvre une conversation privée ; [2] recherchez une conversation.",
         "Tapez votre message en bas : <b>Entrée</b> pour envoyer, <b>Maj + Entrée</b> pour aller à la ligne, [5] <b>@</b> pour mentionner un agent, [6] Envoyer.",
       ]},
      {'id': 'f61', 'img': '61_notifications', 'recadrage': (840, 0, 1440, 360), 'legende': 'Notifications (cloche)',
       'marques': [(1, NOTIFS, 'g', 40), (2, ('Tout marquer comme lu',), 'g', 30), (3, [1055, 100, 330, 117], 'g', 30)],
       'etapes': [
         "[1] La cloche affiche le nombre de notifications non lues. [3] Un clic sur une notification ouvre l'élément concerné : ici, le comptable a modifié les besoins du projet PRJ-0001.",
         "[2] <b>Tout marquer comme lu</b> vide le compteur.",
         "L'<b>Aide</b> (point d'interrogation de la barre du haut) reprend, par rôle, ce que vous pouvez faire dans M-FINAPP, avec une recherche.",
       ]},
    ],
  },
]

CIRCUIT = {
    'titre': "Le circuit d'un besoin : de la logistique à l'exécution",
    'resume': "La logistique exprime le besoin, le comptable le chiffre en budget, le DFIN et le DA le valident, "
              "les achats sont payés par la caisse, puis la logistique affecte les biens reçus au projet.",
    'etapes': [
        ('', 'Logistique', "Crée le <b>projet</b> (Logistique › Projets › Nouveau projet), saisit la <b>liste des besoins</b> (désignation, nature achat divers ou acquisition, unité, quantité, prix estimé) puis clique sur <b>Envoyer au comptable</b>. Statut du projet : <i>Envoyé au comptable</i>."),
        ('alt', 'Comptable', "Dans Budgets › Projets à budgéter, crée un sous-compte « Projet — … » par besoin (6588 pour un achat divers ; 6058 ou 21-24 pour une acquisition) et le <b>budget du projet</b>, aussitôt soumis. Il peut aussi <b>retourner</b> le projet à la logistique avec un motif (statut <i>Retourné</i>) : la logistique corrige et renvoie. Le projet passe à <i>Budgété</i>."),
        ('alt', 'DFIN', "<b>Vérifie</b> le budget du projet (circuit : <i>Chez le DFIN (à vérifier)</i>), puis le transmet au DA (<i>Validé DFIN · chez le DA</i>)."),
        ('alt', 'DA', "<b>Approuve</b> le budget (<i>Validé DA · à exécuter</i>) ou le <b>rejette</b> (<i>Budget rejeté</i>)."),
        ('alt', 'DFIN', "<b>Met le budget en exécution</b> (<i>Exécuté par le DFIN</i>) : les achats du projet peuvent commencer."),
        ('alt', 'Achats et caisse', "Chaque achat passe par une <b>note de frais</b> imputée sur un compte « Projet — … » : vérifiée par le DFIN, validée par le DA, puis <b>payée par la caisse</b>. La logistique suit ces notes dans l'onglet Dépenses du projet."),
        ('', 'Stock commun des projets', "Au paiement, le bien arrive automatiquement dans le <b>stock commun des projets</b> : il est <b>engagé</b> au budget du projet."),
        ('', 'Logistique', "<b>Affecte</b> le bien au projet qui le reçoit : il entre dans la <b>fiche de stock</b> du projet et devient <b>exécuté</b>. Ensuite : sorties (bien utilisé), ajustements, retours au stock commun, ajustement ou annulation d'une affectation."),
        ('fin', 'Clôture', "Chantier terminé : la logistique <b>clôture</b> le projet. Les biens non utilisés et non amortis peuvent être retournés au stock commun puis affectés à un autre projet."),
    ],
    'apres': '<table class="tableau"><tr><th>Statut du projet</th><th>Étape du circuit du budget</th></tr>'
             '<tr><td>Brouillon · Envoyé au comptable · Retourné · Budgété · Clôturé</td>'
             '<td>Budget en brouillon → Chez le DFIN (à vérifier) → Validé DFIN · chez le DA → Validé DA · à exécuter → Exécuté par le DFIN · '
             '(Budget rejeté, Budget clôturé)</td></tr></table>'
             '<p class="note">Vert : la logistique · bleu : comptabilité, direction et caisse · brun : fin du projet. '
             'Les compteurs du projet suivent ce circuit : <b>Prévu</b> (budget), <b>Engagé</b> (biens dans le stock commun), '
             '<b>Exécuté</b> (biens affectés), <b>Reste</b>.</p>',
}

NON_CAPTURE = [
    ("Camions de minerais", "le module MINE n'est pas activé : l'entrée n'apparaît pas dans le menu et la page renvoie au tableau de bord."),
    ("Saisie de la liste de besoins et « Envoyer au comptable »", "le seul projet (Kasompo, PRJ-0001) est déjà budgété : son onglet Besoins est en lecture seule. Il aurait fallu créer un projet de démonstration. Les étapes sont décrites d'après l'écran."),
    ("Affectation depuis le stock commun des projets", "le stock commun est vide (aucun bien payé en attente) : le formulaire Projet / Quantité / Affecter n'est pas affiché."),
    ("Comptage et validation d'un inventaire (entrepôts et patrimoine)", "aucun inventaire n'est ouvert ; en ouvrir un pour la capture aurait créé un inventaire réel."),
    ("Écrans avec données : état du stock valorisé, mouvements validés, grand livre, biens, étiquettes QR, plan d'amortissement, sorties de consommables, véhicules, trajets", "la base a été ressaisie le 30/11/2026 et ne contient encore ni article en stock, ni bien, ni consommable, ni véhicule : ces écrans sont capturés vides."),
    ("« Affecter une acquisition » et sortie d'un bien du projet", "aucune immobilisation libre ; la fenêtre Sortie est la même que celle de l'ajustement (quantité et commentaire)."),
    ("Messagerie avec conversations, notes de frais du compte", "aucun message ni aucune note pour ce compte au moment des captures."),
]
