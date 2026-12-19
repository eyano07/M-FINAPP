# Tutoriels PDF par rôle

Génère les tutoriels illustrés de M-FINAPP : captures d'écran de l'application, annotées
d'encadrés rouges numérotés et de flèches, assemblées en PDF avec une page de titre, un
sommaire, une section par fonctionnalité, une page « circuit » et une annexe de ce qui n'a
pas pu être capturé. Les PDF produits sont dans `frontend-web/public/tutoriels/` : l'application les sert, et la page Aide
propose de les télécharger (liste `TUTORIELS` de `frontend-web/pages/aide.vue`).

| Rôle | Contenu | PDF |
|---|---|---|
| Logistique et gestionnaire du patrimoine | `contenu_logistique.py` | `Tutoriel_Logistique_M-FINAPP.pdf` |
| DA | `contenu_da.py` | `Tutoriel_DA_M-FINAPP.pdf` |
| DFIN | `contenu_dfin.py` | `Tutoriel_DFIN_M-FINAPP.pdf` |
| Comptable | `contenu_comptable.py` | `Tutoriel_Comptable_M-FINAPP.pdf` |
| DRH | `contenu_drh.py` | `Tutoriel_DRH_M-FINAPP.pdf` |

## Installation

Il faut Python 3 et Google Chrome (ou passer `MBSC_NAVIGATEUR=chromium` après
`playwright install chromium`).

```bash
cd outils/tutoriels
python3 -m venv .venv
./.venv/bin/pip install playwright pillow
```

## Régénérer un tutoriel

L'application doit tourner (par défaut sur `http://localhost`, sinon `MBSC_URL=...`).

```bash
# 1. Captures : une seule tentative de connexion, le mot de passe n'est lu que dans MBSC_MDP
MBSC_MDP='…' ./.venv/bin/python capturer.py contenu_da da_rk
# 2. Annotations (encadrés, pastilles, flèches, recadrage)
./.venv/bin/python annoter.py contenu_da
# 3. PDF dans frontend-web/public/tutoriels/
./.venv/bin/python construire.py contenu_da
```

Aucune donnée n'est enregistrée pendant les captures : les fenêtres de saisie sont ouvertes
puis refermées. Les captures (`captures/`) et les images annotées (`annotees/`) ne sont pas
versionnées, car elles contiennent des données de la base.

## Modifier un tutoriel

Tout le contenu d'un rôle est dans son module `contenu_*.py` :

- `CAPTURES` : les écrans à capturer, avec leurs actions (cliquer un bouton, un onglet…) ;
- `SECTIONS` : pour chaque figure, la capture, le recadrage, les repères (`marques`) et les
  étapes. Dans le texte, `[3]` devient la pastille rouge n° 3 ;
- `CIRCUIT` et `NON_CAPTURE` : la page « circuit » et l'annexe.

Un repère vise un élément par son texte (cherché dans le `.elems.json` de la capture) ou par
une boîte `[x, y, largeur, hauteur]`. Pour connaître les éléments d'un écran :
`MBSC_DETAIL=1 MBSC_MDP='…' ./.venv/bin/python capturer.py contenu_da da_rk d03_seuils`.
`planche.py` assemble des captures en une planche pour les relire d'un coup d'œil.

Le PDF logistique a été produit le 3 décembre 2026 par une première version de ces scripts ;
`contenu_logistique.py` en reprend le contenu mais n'a pas encore été relancé (les écrans de
projet visent le projet d'identifiant 2).
