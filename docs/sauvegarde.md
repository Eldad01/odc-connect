# Sauvegarde et restauration de la base ODC CONNECT

Exigence (cahier des charges, section 4.3) : sauvegarde quotidienne de la base et des attestations,
conservée 7 jours (les PDF des offres, les images et PDF des publications, les PDF du Classroom et les médias des groupes sont sauvegardés de la même façon) ; restauration testée avant la mise en production, en moins de 4 heures.

## Lancer une sauvegarde

Depuis la racine du projet, la base étant démarrée (`docker compose start db`) :

    bash scripts/sauvegarde.sh

Sous Windows, utiliser Git Bash. Les fichiers sont créés dans `sauvegardes/` :
`base_AAAA-MM-JJ_HHMM.dump` (la base), `attestations_AAAA-MM-JJ_HHMM.tar.gz` (les attestations)
`offres_AAAA-MM-JJ_HHMM.tar.gz` (les PDF des offres, dossier `backend/donnees/offres`)
`publications_AAAA-MM-JJ_HHMM.tar.gz` (les images et PDF des publications, dossier `backend/donnees/publications`)
`classroom_AAAA-MM-JJ_HHMM.tar.gz` (les PDF du Classroom, dossier `backend/donnees/classroom`)
et `groupes_AAAA-MM-JJ_HHMM.tar.gz` (bannières et photos des groupes, dossier `backend/donnees/groupes`).
Un dossier qui n'existe pas encore (aucun fichier envoyé) est simplement ignoré.
Les fichiers de plus de 7 jours sont supprimés automatiquement.

## Planifier la sauvegarde sur le serveur (une fois par jour, à 2 h)

Sur le serveur Linux, ouvrir la planification avec `crontab -e` et ajouter :

    0 2 * * * cd /opt/odc-connect && bash scripts/sauvegarde.sh >> /var/log/odc-sauvegarde.log 2>&1

(Remplacer `/opt/odc-connect` par le dossier du projet sur le serveur.)

Important : copier aussi régulièrement le dossier `sauvegardes/` sur une autre machine.
Une sauvegarde gardée seulement sur le serveur disparaît avec lui en cas de panne du disque.

## Restaurer

1. Arrêter l'API.
2. Restaurer la base (le script demande de taper OUI) :

   bash scripts/restauration.sh sauvegardes/base_AAAA-MM-JJ_HHMM.dump

3. Restaurer les attestations :

   mkdir -p backend/donnees/attestations
   tar -xzf sauvegardes/attestations_AAAA-MM-JJ_HHMM.tar.gz -C backend/donnees/attestations

4. Restaurer les PDF des offres (si la sauvegarde en contient) :

   mkdir -p backend/donnees/offres
   tar -xzf sauvegardes/offres_AAAA-MM-JJ_HHMM.tar.gz -C backend/donnees/offres

5. Restaurer les images des publications (si la sauvegarde en contient) :

   mkdir -p backend/donnees/publications
   tar -xzf sauvegardes/publications_AAAA-MM-JJ_HHMM.tar.gz -C backend/donnees/publications

6. Restaurer les PDF du Classroom (si la sauvegarde en contient) :

   mkdir -p backend/donnees/classroom
   tar -xzf sauvegardes/classroom_AAAA-MM-JJ_HHMM.tar.gz -C backend/donnees/classroom

7. Restaurer les médias des groupes (si la sauvegarde en contient) :

   mkdir -p backend/donnees/groupes
   tar -xzf sauvegardes/groupes_AAAA-MM-JJ_HHMM.tar.gz -C backend/donnees/groupes

8. Relancer l'API et vérifier `GET /actuator/health` et `GET /statistiques`.

## Compte rendu du test de restauration

| Date       | Fichier restauré          | Durée              | Résultat                                       | Testé par |
| ---------- | ------------------------- | ------------------ | ---------------------------------------------- | --------- |
| 21/12/2026 | base_2026-12-21_1118.dump | moins d'une minute | Réussi : API relancée, statistiques identiques | (ton nom) |
