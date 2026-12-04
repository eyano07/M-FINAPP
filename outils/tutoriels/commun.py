"""Éléments partagés par les contenus des tutoriels."""


def menu(y):
    """Encadré d'une entrée du menu latéral, d'après le centre vertical y de l'entrée (capture 1440 px de large)."""
    return [20, y - 18, 226, 36]


# Icônes de la barre du haut (soleil, aide, messagerie, notifications, compte), en pixels de la capture.
BARRE_HAUT = [1240, 8, 196, 44]
NOTIFS = [1360, 10, 40, 40]

PIED = "Version 2.8 de l'application · captures du 4 décembre 2026"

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
                       "réserve fixée par le DA pour chaque priorité. L'écriture comptable est générée au paiement."),
        ('fin', 'Après paiement', "Le comptable suit la note dans la comptabilité. S'il a moins dépensé que prévu, l'émetteur "
                                   "<b>réduit la note</b> et rend la différence à la caisse (retour de fonds)."),
    ],
    'apres': '<table class="tableau"><tr><th>Statuts d\'une note</th><th>Qui la voit</th></tr>'
             '<tr><td>Brouillon → Soumise → Vérifiée DFIN → Validée DA → À payer → Payée · (Rejetée, Annulée)</td>'
             '<td>Le DA ne voit une note qu\'après la vérification du DFIN. Chacun voit les notes qu\'il a créées et celles '
             'qui attendent son action.</td></tr></table>',
}
