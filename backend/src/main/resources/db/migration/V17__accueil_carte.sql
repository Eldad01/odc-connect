-- V17 : checklist d'accueil (lot 11). Date de la première visite de la carte des
-- membres, notée par PUT /accueil/carte-visitee ; vide tant que la carte n'a pas été ouverte.
ALTER TABLE utilisateur ADD COLUMN carte_visitee_le TIMESTAMP;
