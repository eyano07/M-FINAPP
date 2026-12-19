"""Tutoriel du Responsable des ressources humaines (DRH). Captures : MBSC_MDP='…' python capturer.py contenu_drh <identifiant DRH>"""
from commun import BARRE_HAUT, NOTIFS

META = {
    'titre_html': 'Tutoriel DRH M-FINAPP',
    'titre_couv': 'La DRH<br>dans M-FINAPP',
    'sous_titre': "Tutoriel illustré pour le Responsable des ressources humaines : fiches des agents (photo, documents, "
                  "compte utilisateur), présences, sorties, bulletins de paie, règlement de la paie, ordres de mission.",
    'pied': "Version 2.8 de l'application · captures et texte du 19 décembre 2026",
    'pied_page': 'Tutoriel DRH',
    'compte': "Les captures ont été prises avec le compte de la DRH (rôle RESP_DRH).",
    'fichier': 'Tutoriel_DRH_M-FINAPP.pdf',
}

CAPTURES = [
    {'nom': 'h01_employes', 'url': '/drh/employes'},
    {'nom': 'h02_nouvel_employe', 'url': '/drh/employes', 'hauteur': 1100, 'actions': [('bouton', 'Nouvel employé')]},
    {'nom': 'h03_fiche_agent', 'url': '/drh/employes', 'hauteur': 1300, 'attente': 4000,
     'actions': [('texte', 'MBSC-001'), ('attendre', 2500)]},
    {'nom': 'h04_presences', 'url': '/drh/presences'},
    {'nom': 'h05_fiche_manuelle', 'url': '/drh/presences/fiche-manuelle'},
    {'nom': 'h06_sorties', 'url': '/drh/sorties'},
    {'nom': 'h07_bulletins', 'url': '/drh/bulletins', 'hauteur': 1100, 'attente': 4000},
    {'nom': 'h08_nouveau_bulletin', 'url': '/drh/bulletins', 'hauteur': 1200, 'actions': [('bouton', 'Nouveau bulletin')]},
    {'nom': 'h09_parametres', 'url': '/drh/parametres-paie', 'hauteur': 1400},
    {'nom': 'h10_provisions', 'url': '/drh/provisions-conges'},
    {'nom': 'h11_missions', 'url': '/drh/missions'},
    {'nom': 'h12_sites', 'url': '/drh/sites'},
    {'nom': 'h13_notifications', 'url': '/drh/employes', 'actions': [('bouton', 'Notifications')]},
]

ETROITES = {'f02'}

SECTIONS = [
  {
    'id': 'employes', 'titre': 'Les fiches des agents',
    'but': "La page Employés regroupe le personnel : matricule, poste, affectation, salaire de base, situation familiale, "
           "compte de rémunérations, conformité à la parafiscalité et statut. La DRH crée, modifie, désactive et réactive les fiches.",
    'figures': [
      {'id': 'f01', 'img': 'h01_employes', 'legende': 'DRH › Employés',
       'marques': [(1, ('Nouvel employé',), 'g', 40), (2, ('Classeur Excel',), 'b', 40),
                   (3, ('Rechercher un employé (nom, matricule...)',), 'b', 30), (4, [1322, 322, 94, 120], 'g', 40),
                   (5, [281, 302, 1134, 78], 'b', 25), (6, BARRE_HAUT, 'b', 40)],
       'etapes': [
         "[1] <b>Nouvel employé</b> ouvre la fiche de saisie. [2] <b>Classeur Excel</b> exporte le registre du personnel.",
         "[3] Recherchez un agent par son nom ou son matricule. La photo de l'agent (ou ses initiales) précède son nom.",
         "[4] <b>Parafiscalité</b> : <i>Conforme</i> ou <i>Non conforme</i> (voir la section suivante).",
         "[5] <b>Un clic sur la ligne</b> d'un agent ouvre sa fiche détaillée, imprimable (section suivante). En bout de ligne "
         "(faire défiler le tableau vers la droite), le crayon modifie la fiche ; l'icône rouge désactive l'agent (il ne reçoit "
         "plus de bulletin), l'icône verte le réactive.",
         "[6] En haut à droite : affichage clair ou nuit, aide, messagerie interne, notifications et votre compte.",
       ]},
      {'id': 'f02', 'img': 'h02_nouvel_employe', 'legende': 'Nouvel employé',
       'marques': [(1, ('Compte utilisateur rattaché (facultatif)',), 'b', 30), (2, ('Ajouter une photo',), 'd', 40),
                   (3, ('Nom complet *',), 'b', 30), (4, ('Salaire de base (USD) *',), 'b', 30),
                   (5, ('Compte de rémunérations dues',), 'b', 30), (6, ('Enregistrer',), 'g', 40)],
       'etapes': [
         "[1] <b>Compte utilisateur rattaché</b> (facultatif) : choisir le compte de connexion de l'agent reprend son nom, son "
         "téléphone, son e-mail, sa fonction et son affectation. Un compte ne peut être rattaché qu'à un seul agent ; l'administrateur "
         "peut aussi faire le lien depuis la création de l'utilisateur.",
         "[2] <b>Photo d'identité</b> (facultative) : format passeport, JPEG, PNG ou WEBP, 5 Mo au plus. <b>Ajouter une photo</b>, "
         "<b>Changer la photo</b> ou <b>Retirer</b>.",
         "[3] Seuls le <b>nom complet</b> et [4] le <b>salaire de base</b> sont obligatoires. La situation familiale et le nombre "
         "d'enfants servent au calcul de l'IPR et des allocations familiales ; l'ancienneté, le diplôme et le rendement aux primes.",
         "[5] Les comptes de l'agent (rémunérations dues 422111…, avances 42111…, prêt 27281…) sont <b>ouverts automatiquement</b> "
         "à l'enregistrement ; ils ne se saisissent pas.",
         "Cochez <b>Agent conforme à la parafiscalité</b> pour un agent déclaré : son IPR, sa CNSS, son INPP et son ONEM sont "
         "comptabilisés, déclarés et affichés au tableau de bord. Non coché, ils sont calculés sur son bulletin à titre informatif "
         "seulement. Cochez <b>Expatrié</b> pour le personnel non national.",
         "[6] <b>Enregistrer</b>. Le matricule (MBSC-…) est attribué automatiquement.",
       ]},
    ],
  },
  {
    'id': 'fiche', 'titre': "Fiche de l'agent : paiements et documents",
    'but': "Un clic sur la ligne d'un agent ouvre sa fiche : photo, identité, contrat, comptes, nombre de fois où il a été payé, "
           "ses bulletins et les documents de son dossier. La fiche s'imprime avec l'en-tête de l'entreprise.",
    'figures': [
      {'id': 'f03', 'img': 'h03_fiche_agent', 'legende': "Fiche de l'agent",
       'marques': [(1, ('Imprimer',), 'b', 40), (2, [1018, 220, 86, 85], 'g', 40), (3, ('IDENTITÉ ET CONTRAT',), 'h', 30),
                   (4, ('PAIEMENTS',), 'h', 30), (5, [336, 806, 768, 259], 'g', 30), (6, ('Contrat de travail Type de document',), 'b', 30),
                   (7, ('Joindre un document',), 'b', 30)],
       'etapes': [
         "[1] <b>Imprimer</b> la fiche (en-tête de l'entreprise, photo, identité, paiements, liste des documents, signature du "
         "responsable RH). <b>Modifier</b> ouvre le formulaire de l'agent.",
         "[2] Le compteur : <b>combien de fois l'agent a été payé</b> et le total versé. Un bulletin compte comme un paiement "
         "quand sa note de paie a été payée par la caisse.",
         "[3] L'identité, le contrat, les comptes de l'agent et son compte utilisateur.",
         "[4] La liste de ses bulletins : période, statut, net à payer, note de paie et date du paiement.",
         "[5] <b>Documents</b> : contrat de travail, CV, certificat d'aptitude physique, certificat de bonne vie et mœurs, copie de la "
         "carte d'identité, carte ONEM, diplôme, autre. Pour chacun : 👁 <b>Afficher</b> (le PDF ou l'image s'ouvre dans l'application), "
         "⬇ <b>Télécharger</b>, 🗑 <b>Retirer</b> (après confirmation). Le fichier est renommé automatiquement « type - nom de "
         "l'agent » (par exemple « Contrat de travail - Claude Mande.pdf »).",
         "Pour en ajouter un : [6] choisissez le <b>type de document</b>, ajoutez une précision si besoin (pour « Autre document », "
         "elle devient son titre), puis [7] <b>Joindre un document</b>. PDF ou image, 3 Mo au plus : une image plus lourde est "
         "compressée automatiquement en gardant sa qualité ; un PDF plus lourd est refusé.",
       ]},
    ],
  },
  {
    'id': 'presences', 'titre': 'Présences, fiche manuelle et sorties',
    'but': "Le pointage du mois alimente les bulletins (jours de présence, congés, maladie, mission). La fiche manuelle fait "
           "émarger sur papier les agents sans compte ; les sorties notent les absences pendant les heures de service.",
    'figures': [
      {'id': 'f04', 'img': 'h04_presences', 'legende': 'DRH › Présences',
       'marques': [(1, ('Décembre Mois',), 'b', 40), (2, ('Fiche manuelle',), 'b', 40), (3, ('Marquer tout présent',), 'b', 40),
                   (4, [281, 268, 1134, 90], 'b', 30)],
       'etapes': [
         "[1] Choisissez le mois et l'année. [2] <b>Fiche manuelle</b> ouvre la liste à faire émarger sur papier ; <b>Imprimer</b> "
         "sort le pointage du mois. [3] <b>Marquer tout présent</b> remplit les jours ouvrables du mois.",
         "[4] Une ligne par agent actif, une colonne par jour : <b>cliquez sur une cellule</b> pour saisir le statut du jour — "
         "Présent (P), Absent (A), Congé (C), Maladie (M), Mission (J), Férié / week-end (F). Un motif est demandé pour une absence, "
         "un congé, une maladie ou une mission.",
       ]},
      {'id': 'f05', 'img': 'h05_fiche_manuelle', 'legende': 'DRH › Fiche manuelle',
       'marques': [(1, ('Depuis les employés',), 'b', 40), (2, ('Ajouter un agent',), 'b', 40), (3, ('Imprimer',), 'b', 40)],
       'etapes': [
         "Choisissez le mois, puis ajoutez les agents à faire émarger : [1] <b>Depuis les employés</b> (agents enregistrés) ou "
         "[2] <b>Ajouter un agent</b> (une personne sans compte, avec son nom et sa fonction). [3] <b>Imprimer</b> la fiche pour "
         "la signature.",
       ]},
      {'id': 'f06', 'img': 'h06_sorties', 'legende': 'DRH › Sorties de travailleurs',
       'marques': [(1, ('Nouvelle sortie',), 'b', 40), (2, [281, 237, 1134, 125], 'b', 30)],
       'etapes': [
         "[1] <b>Nouvelle sortie</b> : l'employé, la date, l'heure de sortie et de retour et le motif.",
         "[2] Chaque sortie : l'employé, la date, l'heure de sortie et de retour, la durée calculée et le motif. Ajoutez, modifiez "
         "ou supprimez une sortie ; le rapport du mois s'imprime.",
       ]},
    ],
  },
  {
    'id': 'bulletins', 'titre': 'Bulletins de paie',
    'but': "La DRH saisit et valide les bulletins du mois, puis demande la clôture au DFIN. Le bulletin calcule le brut, la CNSS, "
           "l'IPR, l'INPP, l'ONEM et le net à payer en dollars et en francs, avec les paramètres de paie.",
    'figures': [
      {'id': 'f07', 'img': 'h07_bulletins', 'legende': 'DRH › Bulletins de paie',
       'marques': [(1, ('Nouveau bulletin',), 'g', 40), (2, ('Demander la clôture au DFIN',), 'b', 40),
                   (3, ('DEBOURS MBSC',), 'b', 40), (4, ('Décembre Mois',), 'd', 40), (5, [281, 289, 1134, 455], 'g', 30),
                   (6, [281, 762, 1134, 126], 'h', 30)],
       'etapes': [
         "[1] <b>Nouveau bulletin</b> : choisissez l'employé ; son salaire et l'avance ouverte sont proposés.",
         "[4] Choisissez le mois et l'année. [6] Chaque bulletin est <i>Brouillon</i>, <i>Validé</i> ou <i>Annulé</i> : l'œil ouvre "
         "le bulletin imprimable ; ✓ valide un brouillon, ↶ le repasse en brouillon, ✕ l'annule.",
         "Tout agent reçoit le même bulletin complet. Pour un agent <b>non conforme</b> à la parafiscalité, l'IPR, la CNSS, l'INPP "
         "et l'ONEM y figurent mais ne sont ni comptabilisés ni déclarés.",
         "[2] Quand tous les bulletins sont validés : <b>Demander la clôture au DFIN</b>. Le DFIN est notifié ; jusqu'à sa décision, "
         "les bulletins du mois sont verrouillés. S'il rejette, son motif s'affiche : corrigez puis redemandez.",
         "[3] <b>DEBOURS MBSC</b> exporte les bulletins du mois en Excel.",
         "[5] <b>Règlement de la paie</b> : une fois le mois clôturé par le DFIN, <b>Créer la note de paie</b> (salaires nets). "
         "Après son paiement par la caisse, <b>Créer la note</b> pour chaque versement fiscal et social (IPR, CNSS, INPP, ONEM). "
         "La paie est comptabilisée au paiement de la note, à la date du paiement.",
       ]},
      {'id': 'f08', 'img': 'h08_nouveau_bulletin', 'legende': 'Nouveau bulletin de paie',
       'marques': [(1, ('Employé *',), 'b', 30), (2, ('% Présence *',), 'b', 30), (3, ('Heures supplémentaires',), 'b', 30),
                   (4, ('Avance sur salaire à déduire',), 'b', 30), (5, ('Enregistrer',), 'g', 40)],
       'etapes': [
         "[1] L'employé et [2] ses jours de présence. [3] Les heures supplémentaires, les primes (ancienneté, diplôme, rendement), "
         "le congé et l'allocation familiale complètent le brut.",
         "[4] L'avance sur salaire et le prêt à déduire : l'avance ouverte de l'agent est proposée, au plus son solde.",
         "[5] <b>Enregistrer</b> crée le bulletin en brouillon.",
       ]},
    ],
  },
  {
    'id': 'parametres', 'titre': 'Paramètres de paie et provision pour congés',
    'but': "Les paramètres fixent les taux du calcul des bulletins ; la provision pour congés payés évalue les droits acquis "
           "par les agents à une date d'arrêté.",
    'figures': [
      {'id': 'f09', 'img': 'h09_parametres', 'legende': 'DRH › Paramètres de paie',
       'marques': [(1, ('% Taux logement',), 'b', 30), (2, ('% Part salariale (pensions)',), 'b', 30), (3, ('% ONEM',), 'b', 30),
                   (4, ('FC Plancher IPR',), 'b', 30)],
       'etapes': [
         "[1] Logement, transport, heures supplémentaires, SMIG et jours ouvrables. [2] Les taux de la CNSS (part salariale et "
         "parts patronales), [3] l'INPP selon l'effectif et l'ONEM.",
         "[4] Le barème de l'IPR : plancher, plafond des retenues, réduction par personne à charge et options (déduire la CNSS "
         "salariale, compter le conjoint). Le nom du directeur et la ville de signature figurent sur les bulletins.",
         "<b>Enregistrer</b>, en bas de la page. Les nouveaux taux s'appliquent aux bulletins créés ou recalculés ensuite.",
       ]},
      {'id': 'f10', 'img': 'h10_provisions', 'legende': 'DRH › Provision pour congés payés',
       'marques': [(1, ("Date d'arrêté",), 'b', 30)],
       'etapes': [
         "[1] Choisissez l'exercice et la date d'arrêté. Pour chaque agent : mois de service, ancienneté, jours acquis, "
         "salaire journalier, congés payés, charges sociales et provision.",
       ]},
    ],
  },
  {
    'id': 'missions', 'titre': 'Ordres de mission et sites',
    'but': "Les ordres de mission envoient un ou plusieurs agents sur un site, avec un chef de mission ; les sites opérationnels "
           "sont les lieux de mission de l'entreprise.",
    'figures': [
      {'id': 'f11', 'img': 'h11_missions', 'legende': 'DRH › Ordres de mission',
       'marques': [(1, ('Nouvel ordre de mission',), 'b', 40), (2, [281, 173, 1134, 125], 'b', 30)],
       'etapes': [
         "[1] <b>Nouvel ordre de mission</b>. [2] Chaque ordre : numéro, type, lieu, départ, retour et agents. Créez un ordre avec le but, le site, les dates, le moyen "
         "de transport et les frais ; ajoutez des <b>employés enregistrés</b> ou des <b>personnes externes</b> et désignez le "
         "<b>chef de mission</b>. L'œil ouvre l'ordre de mission imprimable.",
       ]},
      {'id': 'f12', 'img': 'h12_sites', 'legende': 'DRH › Sites opérationnels',
       'marques': [(1, ('Nouveau site',), 'b', 40)],
       'etapes': [
         "[1] <b>Nouveau site</b> : son nom et sa localisation. Le tableau donne le nom, la localisation et le statut de chaque site. Un site inactif n'est plus proposé dans les ordres de mission.",
       ]},
    ],
  },
  {
    'id': 'notifications', 'titre': 'Notifications et messagerie',
    'but': "La cloche signale ce qui vous concerne : décision du DFIN sur la clôture de la paie, paiement d'une note de paie… "
           "La messagerie interne permet d'échanger avec les autres agents.",
    'figures': [
      {'id': 'f13', 'img': 'h13_notifications', 'legende': 'Notifications',
       'marques': [(1, NOTIFS, 'g', 40), (2, ('Tout marquer comme lu',), 'g', 30)],
       'etapes': [
         "[1] La cloche affiche le nombre de notifications non lues ; un clic sur une notification ouvre l'élément concerné. "
         "[2] <b>Tout marquer comme lu</b> vide le compteur.",
         "La <b>messagerie</b> (icône à bulles, à gauche de la cloche) ouvre le fil général, les groupes et les messages privés.",
       ]},
    ],
  },
]

CIRCUIT = {
    'titre': "Le circuit de la paie",
    'resume': "La DRH prépare et valide les bulletins, le DFIN clôture le mois, la note de paie suit le circuit des notes de "
              "frais, la caisse paie ; la paie est comptabilisée au paiement, puis les versements à l'État suivent.",
    'etapes': [
        ('', 'DRH', "Pointe les <b>présences</b>, crée les <b>bulletins</b> du mois et les <b>valide</b>, puis <b>demande la clôture "
                    "au DFIN</b>. Les bulletins du mois sont verrouillés jusqu'à sa décision."),
        ('alt', 'DFIN', "<b>Clôture la période</b>, ou rejette la demande en motivant : la DRH corrige puis redemande."),
        ('', 'DRH', "Crée la <b>note de paie</b> du mois (salaires nets) depuis le règlement de la paie."),
        ('alt', 'DFIN, DA', "La note de paie suit le circuit habituel : vérification par le DFIN, validation par le DA, transmission "
                            "à la trésorerie."),
        ('', 'Caisse', "<b>Paie</b> la note. La pièce de paie est écrite à la date du paiement (SYSCOHADA)."),
        ('fin', 'DRH', "Crée les notes de <b>versement fiscal et social</b> (IPR, CNSS, INPP, ONEM), pour les seuls agents conformes "
                       "à la parafiscalité ; elles suivent le même circuit."),
    ],
    'apres': '<table class="tableau"><tr><th>Statuts d\'un bulletin</th><th>Ce qui est possible</th></tr>'
             '<tr><td>Brouillon → Validé → Clôturé · (Annulé)</td>'
             '<td>Un brouillon se modifie et se valide ; un bulletin validé peut repasser en brouillon tant que le mois n\'est pas '
             'clôturé ; un bulletin annulé peut être supprimé définitivement.</td></tr></table>',
}

NON_CAPTURE = [
    ("Bulletin imprimable", "ouvert par l'œil d'un bulletin ; aucun bulletin n'existait au moment des captures."),
    ("Règlement de la paie (notes de paie et de versement)", "apparaît une fois le mois clôturé par le DFIN ; décrit d'après l'écran."),
    ("Aperçu d'un document de l'agent", "s'ouvre au clic sur 👁 dans la fiche de l'agent ; décrit dans la section « Fiche de l'agent »."),
]
