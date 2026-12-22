-- V2 : formations suivies (parcours et periodes), attestations, candidatures et blocage des comptes (CDC v2.1)
-- 1. Blocage du compte apres 5 echecs de connexion (section 4.2)
ALTER TABLE utilisateur
ADD COLUMN nombre_echecs INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN bloque_jusqua TIMESTAMP;
-- 2. Parcours : une formation suivie par un participant (une seule fois par formation)
CREATE TABLE parcours (
    id BIGSERIAL PRIMARY KEY,
    participant_id BIGINT NOT NULL REFERENCES utilisateur (id) ON DELETE CASCADE,
    formation_id BIGINT NOT NULL REFERENCES formation (id),
    CONSTRAINT uk_parcours UNIQUE (participant_id, formation_id)
);
-- 3. Periodes : chaque session suivie, verifiee separement (US 10, RG 13)
CREATE TABLE periode_parcours (
    id BIGSERIAL PRIMARY KEY,
    parcours_id BIGINT NOT NULL REFERENCES parcours (id) ON DELETE CASCADE,
    date_debut DATE,
    date_fin DATE,
    statut VARCHAR(20) NOT NULL CHECK (statut IN ('EN_COURS', 'TERMINEE', 'ABANDONNEE')),
    certificat_obtenu BOOLEAN NOT NULL DEFAULT FALSE,
    verification VARCHAR(20) NOT NULL DEFAULT 'EN_ATTENTE' CHECK (
        verification IN ('EN_ATTENTE', 'VALIDE', 'REFUSE')
    ),
    motif_refus VARCHAR(500),
    date_declaration TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_periode_dates CHECK (
        date_debut IS NULL
        OR date_fin IS NULL
        OR date_fin >= date_debut
    ),
    CONSTRAINT ck_periode_motif CHECK (
        verification <> 'REFUSE'
        OR motif_refus IS NOT NULL
    )
);
-- 4. Attestation jointe a une periode (RG 13, RG 15)
CREATE TABLE attestation (
    id BIGSERIAL PRIMARY KEY,
    periode_id BIGINT NOT NULL UNIQUE REFERENCES periode_parcours (id) ON DELETE CASCADE,
    nom_origine VARCHAR(255) NOT NULL,
    type_fichier VARCHAR(10) NOT NULL CHECK (type_fichier IN ('PDF', 'JPG', 'PNG')),
    taille BIGINT NOT NULL CHECK (
        taille > 0
        AND taille <= 5242880
    ),
    emplacement VARCHAR(255) NOT NULL UNIQUE,
    date_depot TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
-- 5. Candidatures declarees (US 11, RG 16)
CREATE TABLE candidature (
    participant_id BIGINT NOT NULL REFERENCES utilisateur (id) ON DELETE CASCADE,
    offre_id BIGINT NOT NULL REFERENCES offre (id) ON DELETE CASCADE,
    date_candidature TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (participant_id, offre_id)
);
-- 6. Reprise : la formation de chaque participant devient son premier parcours, avec une periode validee
INSERT INTO parcours (participant_id, formation_id)
SELECT id,
    formation_id
FROM utilisateur
WHERE formation_id IS NOT NULL;
INSERT INTO periode_parcours (parcours_id, statut, verification)
SELECT id,
    'TERMINEE',
    'VALIDE'
FROM parcours;
-- 7. Suppression de l'ancienne colonne
ALTER TABLE utilisateur DROP CONSTRAINT ck_utilisateur_formation;
ALTER TABLE utilisateur DROP COLUMN formation_id;
-- 8. Index pour les recherches frequentes
CREATE INDEX idx_parcours_formation ON parcours (formation_id);
CREATE INDEX idx_periode_parcours ON periode_parcours (parcours_id);
CREATE INDEX idx_periode_verification ON periode_parcours (verification);
CREATE INDEX idx_candidature_offre ON candidature (offre_id);