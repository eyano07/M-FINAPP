#!/bin/sh
# Vide la base de données de M-FINAPP. Deux modes :
#
#   sh outils/vider-base.sh                               (depuis la racine du projet, conteneurs démarrés)
#   sh outils/vider-base.sh --complet [--admin EMAIL]
#
# Mode normal : garde le plan comptable, les rôles, les utilisateurs et les configurations ; vide l'activité.
#   Conservé : plan comptable (comptes_ohada, comptes_anciens_numeros), rôles et droits, utilisateurs (préférences,
#   double authentification, téléphones), paramètres (entreprise, comptabilité, sécurité, instance, priorité des notes,
#   IA, mail, e-MCF, restaurant, paie), modules activés, taux de TVA et groupes de taxe DGI, caisses et banques, taux de
#   change, services budgétaires, emplacements et entrepôts, historique des migrations (flyway).
#   Vidé : tout le reste (budgets, notes, pièces, grand livre, transactions, immobilisations, inventaires, stock, ventes,
#   restaurant, RH, notifications, messagerie...).
#
# Mode --complet (30/11/2026) : remise à zéro presque totale.
#   Conservé : le seul compte administrateur (admin@mbsc.cd, ou celui de --admin) avec ses rôles, les rôles et leurs
#   droits, le plan comptable, l'historique des migrations (flyway).
#   Vidé : tout le reste, y compris les autres utilisateurs, les paramètres, les modules, les taux, les caisses et
#   banques, les entrepôts et les services budgétaires. Les comptes de projets créés automatiquement (« Projets » et
#   « Projet — … », V167) sont aussi retirés du plan comptable : ils n'ont plus de sens sans les projets.
#   Après le vidage, ressaisir les paramètres de l'entreprise, les caisses et banques, les taux, etc.
#
# Étapes (les deux modes) :
#   1. sauvegarde complète dans sauvegardes/base-avant-vidage-AAAAMMJJ-HHMM.dump (restauration : voir en bas) ;
#   2. confirmation : taper VIDER ;
#   3. arrêt du serveur (backend), vidage en une seule transaction, numérotation remise à 1, redémarrage.
# Les compteurs de sous-comptes (banque, mobile money, consommables) ne sont pas remis à zéro : ils numérotent des
# comptes du plan comptable, qui est gardé.
#
# Les fichiers joints (photos, factures, pièces jointes) restent sur le disque du serveur ; seules leurs fiches partent.
# Vérifier que SEED_ENABLED=false dans .env : sinon les données de démonstration reviennent au redémarrage.
#
# Restaurer la sauvegarde (remplace toute la base) :
#   docker compose stop backend
#   docker compose exec -T db pg_restore -U <utilisateur> -d <base> --clean --if-exists < sauvegardes/<fichier>.dump
#   docker compose start backend
set -e
cd "$(dirname "$0")/.."

COMPLET=0
ADMIN="admin@mbsc.cd"
while [ $# -gt 0 ]; do
  case "$1" in
    --complet) COMPLET=1 ;;
    --admin) shift; ADMIN="${1:?--admin attend l'adresse (ou l'identifiant) du compte à garder}" ;;
    --aide|-h) sed -n '2,37p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) echo "Argument inconnu : $1 (voir --aide)"; exit 1 ;;
  esac
  shift
done
case "$ADMIN" in *"'"*|*'\'*) echo "Adresse invalide : $ADMIN"; exit 1 ;; esac

UTILISATEUR=$(sed -n 's/^POSTGRES_USER=//p' .env | head -1)
BASE=$(sed -n 's/^POSTGRES_DB=//p' .env | head -1)
[ -n "$UTILISATEUR" ] && [ -n "$BASE" ] || { echo "POSTGRES_USER / POSTGRES_DB introuvables dans .env"; exit 1; }
grep -q '^SEED_ENABLED=false' .env || echo "⚠ SEED_ENABLED n'est pas à false dans .env : les données de démonstration reviendront."

psql_base() { docker compose exec -T db psql -v ON_ERROR_STOP=1 -U "$UTILISATEUR" -d "$BASE" "$@"; }

ADMIN_ID=0
if [ "$COMPLET" = 1 ]; then
  ADMIN_ID=$(psql_base -Atc "SELECT id FROM users WHERE email = '$ADMIN'" < /dev/null)
  [ -n "$ADMIN_ID" ] || { echo "Compte $ADMIN introuvable : rien n'a été supprimé (préciser --admin)."; exit 1; }
  AUTRES=$(psql_base -Atc "SELECT count(*) FROM users WHERE id <> $ADMIN_ID" < /dev/null)
  PROJETS=$(psql_base -Atc "SELECT count(*) FROM comptes_ohada WHERE manuel AND libelle ILIKE 'projet%'" < /dev/null)
  echo "Mode complet : on garde $ADMIN, les rôles et le plan comptable."
  echo "  À supprimer en plus de l'activité : $AUTRES autre(s) utilisateur(s), $PROJETS compte(s) de projets, tous les paramètres."
fi

mkdir -p sauvegardes
FICHIER="sauvegardes/base-avant-vidage-$(date +%Y%m%d-%H%M).dump"
docker compose exec -T db pg_dump -U "$UTILISATEUR" -d "$BASE" -Fc < /dev/null > "$FICHIER"
echo "Sauvegarde : $FICHIER ($(du -h "$FICHIER" | cut -f1))"

printf "Vider la base %s (irréversible sans la sauvegarde) ? Tapez VIDER pour continuer : " "$BASE"
read -r REPONSE || REPONSE=""
[ "$REPONSE" = "VIDER" ] || { echo "Annulé : rien n'a été supprimé."; exit 0; }

if [ "$COMPLET" = 1 ]; then
  GARDER="'comptes_ohada','comptes_anciens_numeros','roles','role_permissions','role_libelles','user_roles','users',
    'flyway_schema_history'"
else
  GARDER="'comptes_ohada','comptes_anciens_numeros','roles','role_permissions','role_libelles','user_roles',
    'users','preferences_utilisateur','double_authentification','appareils_push','jetons_widget',
    'parametres_comptables','parametres_entreprise','parametres_instance','parametres_priorite_note','parametres_securite',
    'parametres_ia','parametres_mail','parametres_emcf','restaurant_parametres','drh_parametres_paie','modules_config',
    'taux_tva','groupes_taxe_dgi','flyway_schema_history',
    'etablissements_tresorerie','taux_change','services_budgetaires','emplacements','entrepots'"
fi

docker compose stop backend < /dev/null
psql_base <<SQL
BEGIN;
DO \$\$
DECLARE
  garder text[] := array[$GARDER];
  liste text;
  s text;
BEGIN
  -- Une table conservée ne doit pas dépendre d'une table vidée (sinon TRUNCATE la viderait aussi ou échouerait).
  IF EXISTS (SELECT 1 FROM pg_constraint c
             WHERE c.contype = 'f' AND c.conrelid::regclass::text = ANY (garder)
               AND NOT (c.confrelid::regclass::text = ANY (garder))) THEN
    RAISE EXCEPTION 'Une table conservée référence une table à vider : script à mettre à jour.';
  END IF;
  SELECT string_agg(format('%I', table_name), ', ') INTO liste
  FROM information_schema.tables
  WHERE table_schema = 'public' AND table_type = 'BASE TABLE' AND table_name <> ALL (garder);
  EXECUTE 'TRUNCATE ' || liste || ' RESTART IDENTITY';
  -- Numéros de référence (NF-, BUD-, pièces, transactions...) : repartent de 1.
  FOREACH s IN ARRAY array['seq_budget','seq_depense_vehicule','seq_immobilisation','seq_inventaire','seq_mouvement_stock',
      'seq_note_frais','seq_piece_brouillon','seq_piece_comptable','seq_production','seq_provision','seq_recu_banque',
      'seq_recu_caisse','seq_recu_mobile_money','seq_retour_vente','seq_trajet','seq_transaction_bancaire',
      'seq_transaction_caisse','seq_transaction_mobile_money','seq_vente'] LOOP
    IF EXISTS (SELECT 1 FROM pg_class WHERE relkind = 'S' AND relname = s) THEN
      EXECUTE format('ALTER SEQUENCE %I RESTART', s);
    END IF;
  END LOOP;

  IF $COMPLET = 1 THEN
    -- Seul l'administrateur reste ; ses rôles sont gardés.
    DELETE FROM user_roles WHERE user_id <> $ADMIN_ID;
    DELETE FROM users WHERE id <> $ADMIN_ID;
    -- Comptes de projets (regroupements « Projets » et sous-comptes « Projet — … ») : créés par l'application
    -- (ComptesProjetService), jamais par les migrations. Plus aucune écriture ni ligne de budget ne les référence.
    DELETE FROM comptes_ohada WHERE manuel AND libelle ILIKE 'projet%';
    -- Les suppressions ci-dessus ont été copiées dans le journal de réplication : il repart vide.
    IF EXISTS (SELECT 1 FROM pg_class WHERE relkind = 'r' AND relname = 'journal_replication') THEN
      TRUNCATE journal_replication RESTART IDENTITY;
    END IF;
  END IF;
END \$\$;
COMMIT;
SQL
docker compose start backend
echo "Base vidée. Sauvegarde conservée : $FICHIER"
