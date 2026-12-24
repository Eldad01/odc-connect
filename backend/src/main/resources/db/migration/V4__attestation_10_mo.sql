-- V4 : les attestations peuvent faire jusqu'à 10 Mo (photo prise au téléphone, PDF scanné).
-- L'importation des participants reste limitée à 5 Mo, mais ce contrôle est fait dans le code Java, pas en base.
ALTER TABLE attestation DROP CONSTRAINT attestation_taille_check;
ALTER TABLE attestation
ADD CONSTRAINT attestation_taille_check CHECK (
        taille > 0
        AND taille <= 10485760
    );
-- 10 Mo = 10 x 1024 x 1024 octets