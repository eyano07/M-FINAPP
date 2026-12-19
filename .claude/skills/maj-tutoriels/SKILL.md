---
name: maj-tutoriels
description: Met à jour les tutoriels PDF illustrés de M-FINAPP (frontend-web/public/tutoriels, téléchargeables depuis la page Aide) après chaque nouvelle fonctionnalité ou modification visible à l'écran. À utiliser à la fin de chaque changement de l'application qui touche un écran, un bouton, un circuit de validation ou un rôle, avant de proposer la fusion.
---

# Mettre à jour les tutoriels PDF après un changement

Les tutoriels illustrés (un PDF par rôle) sont produits par `outils/tutoriels/` et servis par l'application depuis
`frontend-web/public/tutoriels/`. La page Aide (`frontend-web/pages/aide.vue`, liste `TUTORIELS`) propose de les
ouvrir et de les télécharger. Ils doivent suivre l'application : **chaque fonctionnalité ou modification visible
met à jour le ou les tutoriels concernés, dans la même branche et la même PR que le changement.**

## 1. Trouver les tutoriels concernés

Repérer les écrans et les rôles touchés par le changement, puis les modules de contenu :

| Rôle(s) | Module | PDF |
|---|---|---|
| LOGISTIQUE, GEST_PATRIMOINE | `contenu_logistique.py` | `Tutoriel_Logistique_M-FINAPP.pdf` |
| DA | `contenu_da.py` | `Tutoriel_DA_M-FINAPP.pdf` |
| DFIN | `contenu_dfin.py` | `Tutoriel_DFIN_M-FINAPP.pdf` |
| COMPTABLE | `contenu_comptable.py` | `Tutoriel_Comptable_M-FINAPP.pdf` |
| RESP_DRH | `contenu_drh.py` | `Tutoriel_DRH_M-FINAPP.pdf` |

Un écran partagé (notes de frais, budgets, projets…) peut toucher plusieurs tutoriels. Un changement purement interne
(calcul, base de données, sans effet à l'écran) n'en touche aucun : le dire dans le récapitulatif et s'arrêter là.

Un rôle sans tutoriel (caissier, DG, restaurant…) : proposer d'en créer un (nouveau `contenu_<role>.py` sur le modèle
de `contenu_da.py`, puis une entrée dans `TUTORIELS` de `aide.vue`) plutôt que de le faire sans demander.

## 2. Mettre à jour le contenu

Dans chaque module concerné (`outils/tutoriels/contenu_*.py`) :

- `CAPTURES` : ajouter ou corriger les écrans (URL, actions : bouton, onglet, fenêtre à ouvrir) ;
- `SECTIONS` : ajouter ou réécrire la section de la fonctionnalité (but, figures, repères `marques`, étapes ; `[3]`
  devient la pastille rouge n° 3). Écrire comme dans l'application : en français, phrases courtes, termes des écrans ;
- `CIRCUIT` / `NON_CAPTURE` : mettre à jour si le circuit de validation change, ou si un écran ne peut pas être capturé
  (expliquer pourquoi dans l'annexe plutôt que d'inventer une capture).

## 3. Régénérer les PDF

L'application modifiée doit être déployée en local (`docker compose build … && docker compose up -d …`).

```bash
cd outils/tutoriels
python3 -m venv .venv && ./.venv/bin/pip install playwright pillow   # une seule fois
```

Les captures se font avec le compte du rôle. **Ne jamais taper ni écrire un mot de passe** : demander à l'utilisateur
de lancer lui-même la capture dans le terminal, avec son mot de passe dans `MBSC_MDP`, par exemple :

```bash
MBSC_MDP='…' ./.venv/bin/python capturer.py contenu_da <identifiant du DA>
```

Puis (sans mot de passe) :

```bash
./.venv/bin/python annoter.py contenu_da
./.venv/bin/python construire.py contenu_da      # écrit frontend-web/public/tutoriels/<fichier>.pdf
```

Si l'utilisateur ne peut pas fournir la connexion, mettre quand même le texte à jour, garder les anciennes captures
pour les écrans inchangés, et noter dans `NON_CAPTURE` les écrans nouveaux non capturés.

## 4. Vérifier et livrer

- Ouvrir le PDF produit (outil Read, quelques pages) : la nouvelle section est là, les pastilles tombent sur les bons
  éléments, rien n'est coupé.
- Les captures brutes (`captures/`, `annotees/`) ne sont pas versionnées (données de la base) : ne versionner que
  les modules de contenu et les PDF.
- Commiter les PDF et les modules dans la branche du changement ; reconstruire et redéployer le frontend pour que la
  page Aide serve la nouvelle version.
- Dans le récapitulatif à l'utilisateur, dire quels tutoriels ont été mis à jour (ou pourquoi aucun).
