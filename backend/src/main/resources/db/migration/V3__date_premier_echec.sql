-- V3 : blocage du compte apres 5 echecs de connexion en 15 minutes (section 4.2)
-- Heure du premier echec de la serie en cours ; vide quand il n'y a aucun echec a compter.
ALTER TABLE utilisateur ADD COLUMN date_premier_echec TIMESTAMP;
