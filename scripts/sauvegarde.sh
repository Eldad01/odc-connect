#!/usr/bin/env bash
# Sauvegarde de la base ODC CONNECT, des attestations, des PDF des offres, des images des publications
# des PDF du Classroom et des medias des groupes, conservee 7 jours (section 4.3).
# A lancer depuis la racine du projet : bash scripts/sauvegarde.sh
# Sur le serveur, elle est planifiee chaque nuit (voir docs/sauvegarde.md).
set -euo pipefail

DOSSIER="${DOSSIER_SAUVEGARDES:-./sauvegardes}"
ATTESTATIONS="${ATTESTATIONS_DOSSIER:-./backend/donnees/attestations}"
OFFRES="${OFFRES_DOSSIER:-./backend/donnees/offres}"
PUBLICATIONS="${PUBLICATIONS_DOSSIER:-./backend/donnees/publications}"
CLASSROOM="${CLASSROOM_DOSSIER:-./backend/donnees/classroom}"
GROUPES="${GROUPES_DOSSIER:-./backend/donnees/groupes}"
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

# 3. Les PDF des offres, si le dossier existe deja
if [ -d "$OFFRES" ]; then
    tar -czf "$DOSSIER/offres_$DATE.tar.gz" -C "$OFFRES" .
fi

# 4. Les images des publications, si le dossier existe deja
if [ -d "$PUBLICATIONS" ]; then
    tar -czf "$DOSSIER/publications_$DATE.tar.gz" -C "$PUBLICATIONS" .
fi

# 5. Les PDF du Classroom, si le dossier existe deja
if [ -d "$CLASSROOM" ]; then
    tar -czf "$DOSSIER/classroom_$DATE.tar.gz" -C "$CLASSROOM" .
fi

# 6. Les medias des groupes (bannieres et photos), si le dossier existe deja
if [ -d "$GROUPES" ]; then
    tar -czf "$DOSSIER/groupes_$DATE.tar.gz" -C "$GROUPES" .
fi

# 7. Suppression des sauvegardes de plus de 7 jours
find "$DOSSIER" -maxdepth 1 -type f \( -name 'base_*.dump' -o -name 'attestations_*.tar.gz' \
    -o -name 'offres_*.tar.gz' -o -name 'publications_*.tar.gz' \
    -o -name 'classroom_*.tar.gz' -o -name 'groupes_*.tar.gz' \) \
    -mtime +$((CONSERVATION_JOURS - 1)) -delete

echo "Sauvegarde terminee : $FICHIER"