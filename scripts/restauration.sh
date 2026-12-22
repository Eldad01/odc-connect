#!/usr/bin/env bash
# Restaure une sauvegarde de la base dans le conteneur odc-db (section 4.3).
# ATTENTION : remplace TOUT le contenu actuel de la base. Arreter l'API avant.
# Utilisation, depuis la racine du projet :
#   bash scripts/restauration.sh sauvegardes/base_2026-12-21_0300.dump
set -euo pipefail

FICHIER="${1:?Indiquez le fichier .dump a restaurer}"
if [ ! -f "$FICHIER" ]; then
    echo "Fichier introuvable : $FICHIER"
    exit 1
fi

read -r -p "Cela remplace TOUTE la base actuelle. Tapez OUI pour continuer : " REPONSE
if [ "$REPONSE" != "OUI" ]; then
    echo "Restauration annulee."
    exit 1
fi

docker exec -i "${CONTENEUR_DB:-odc-db}" sh -c 'pg_restore -U "$POSTGRES_USER" -d "$POSTGRES_DB" --clean --if-exists --no-owner' < "$FICHIER"

echo "Restauration terminee. Vous pouvez relancer l'API."