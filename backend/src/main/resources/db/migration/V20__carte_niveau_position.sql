-- Lot 12 : carte des membres conforme au prototype (D01, D05, M05, D15, M14).

-- 1. Niveau de précision choisi par chaque membre pour sa position : le serveur
--    arrondit la position à ce niveau dès réception (QUARTIER : 0,01°, VILLE : 0,1°,
--    PAYS : 1°, CONTINENT : 10°). Gardé même quand le partage est désactivé.
ALTER TABLE utilisateur
    ADD COLUMN niveau_position VARCHAR(10) NOT NULL DEFAULT 'VILLE'
        CONSTRAINT ck_utilisateur_niveau_position
        CHECK (niveau_position IN ('QUARTIER', 'VILLE', 'PAYS', 'CONTINENT'));

-- 2. Suppression VOULUE de tous les partages de position existants (et de leurs
--    destinataires, par ON DELETE CASCADE) :
--    - le partage est désormais désactivé par défaut, y compris pour les comptes
--      existants : chacun le réactive lui-même ;
--    - les positions enregistrées avant ce lot sont exactes (non arrondies) : on ne
--      garde jamais une position exacte en base.
DELETE FROM partage_position;
