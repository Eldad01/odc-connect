-- V9 : offres conformes au prototype (lieu, durée, contrat, missions, lien, e-mail,
--      PDF de l'offre et date de clôture).
-- 1. Nouvelles informations de l'offre (toutes facultatives)
ALTER TABLE offre
ADD COLUMN lieu VARCHAR(100),
    ADD COLUMN duree VARCHAR(50),
    ADD COLUMN contrat VARCHAR(3) CHECK (contrat IN ('CDI', 'CDD')),
    ADD COLUMN lien_site VARCHAR(500),
    ADD COLUMN email_contact VARCHAR(255),
    ADD COLUMN date_cloture TIMESTAMP,
    ADD COLUMN pdf_nom_origine VARCHAR(255),
    ADD COLUMN pdf_taille BIGINT CHECK (
        pdf_taille > 0
        AND pdf_taille <= 10485760 -- 10 Mo, comme les attestations
    ),
    ADD COLUMN pdf_emplacement VARCHAR(255);
-- Les trois informations du PDF sont toutes présentes, ou toutes absentes
ALTER TABLE offre
ADD CONSTRAINT ck_offre_pdf_complet CHECK (
        (
            pdf_nom_origine IS NULL
            AND pdf_taille IS NULL
            AND pdf_emplacement IS NULL
        )
        OR (
            pdf_nom_origine IS NOT NULL
            AND pdf_taille IS NOT NULL
            AND pdf_emplacement IS NOT NULL
        )
    );
-- 2. Missions : liste ordonnée de phrases courtes
CREATE TABLE offre_mission (
    offre_id BIGINT NOT NULL REFERENCES offre (id) ON DELETE CASCADE,
    ordre INTEGER NOT NULL CHECK (ordre >= 0),
    texte VARCHAR(300) NOT NULL CHECK (length(trim(texte)) > 0),
    PRIMARY KEY (offre_id, ordre)
);
-- 3. Reprise : l'ancien contact va dans email_contact s'il contient « @ », sinon dans lien_site.
--    La colonne contact_candidature est gardée en lecture, mais n'est plus écrite.
UPDATE offre
SET email_contact = left(trim(contact_candidature), 255)
WHERE contact_candidature LIKE '%@%';
UPDATE offre
SET lien_site = trim(contact_candidature)
WHERE contact_candidature NOT LIKE '%@%'
    AND trim(contact_candidature) <> '';
ALTER TABLE offre
ALTER COLUMN contact_candidature DROP NOT NULL;
-- 4. Date de clôture des offres déjà expirées : leur date limite. Pour une offre déjà
--    clôturée à la main, la date n'est pas connue : elle reste vide.
UPDATE offre
SET date_cloture = date_limite
WHERE statut = 'EXPIREE';
