#!/usr/bin/env bash
# Sauvegarde de la base ODC CONNECT et des attestations, conservee 7 jours (section 4.3).
# A lancer depuis la racine du projet : bash scripts/sauvegarde.sh
# Sur le serveur, elle est planifiee chaque nuit (voir docs/sauvegarde.md).
set -euo pipefail

DOSSIER="${DOSSIER_SAUVEGARDES:-./sauvegardes}"
ATTESTATIONS="${ATTESTATIONS_DOSSIER:-./backend/donnees/attestations}"
CONSERVATION_JOURS=7
DATE=$(date +%Y-%m-%d_%H%M)

mkdir -p "$DOSSIER"

# 1. La base : pg_dump dans le conteneur, au format compresse de PostgreSQL (-Fc).
#    On ecrit d'abord un fichier temporaire : une sauvegarde ratee ne remplace jamais une bonne.
FICHIER="$DOSSIER/base_$DATE.dump"
docker exec "${CONTENEUR_DB:-odc-db}" sh -c 'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc' > "$FICHIER.tmp"
mv "$FICHIER.tmp" "$FICHIER"

# 2. Les attestations, si le dossier existe deja
if [ -d "$ATTESTATIONS" ]; then
    tar -czf "$DOSSIER/attestations_$DATE.tar.gz" -C "$ATTESTATIONS" .
fi

# 3. Suppression des sauvegardes de plus de 7 jours
find "$DOSSIER" -maxdepth 1 -type f \( -name 'base_*.dump' -o -name 'attestations_*.tar.gz' \) \
    -mtime +$((CONSERVATION_JOURS - 1)) -delete

echo "Sauvegarde terminee : $FICHIER"