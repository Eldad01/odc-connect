-- V10 : événements (ateliers, webinaires, rencontres, alumni), leur déroulé et les inscriptions.
-- 1. Événements : d'un groupe (lot 1), ou de toute la communauté si groupe_id est vide
CREATE TABLE evenement (
    id BIGSERIAL PRIMARY KEY,
    titre VARCHAR(150) NOT NULL CHECK (length(trim(titre)) > 0),
    description VARCHAR(5000),
    type VARCHAR(10) NOT NULL CHECK (type IN ('ATELIER', 'WEBINAIRE', 'RENCONTRE', 'ALUMNI')),
    debut TIMESTAMP NOT NULL,
    fin TIMESTAMP NOT NULL,
    format VARCHAR(10) NOT NULL CHECK (format IN ('EN_LIGNE', 'PRESENTIEL')),
    lieu VARCHAR(150),
    lien_visio VARCHAR(500),
    places INTEGER CHECK (places >= 1), -- vide : places illimitées
    groupe_id BIGINT REFERENCES groupe (id),
    organisateur_id BIGINT NOT NULL REFERENCES utilisateur (id),
    date_creation TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_evenement_dates CHECK (fin > debut),
    CONSTRAINT ck_evenement_lieu CHECK (format <> 'PRESENTIEL' OR lieu IS NOT NULL),
    CONSTRAINT ck_evenement_visio CHECK (format <> 'EN_LIGNE' OR lien_visio IS NOT NULL)
);
-- Vue du mois et « à venir » : par date de début ; événements d'un groupe
CREATE INDEX idx_evenement_debut ON evenement (debut);
CREATE INDEX idx_evenement_groupe ON evenement (groupe_id, debut);
-- 2. Déroulé de l'événement, dans l'ordre
CREATE TABLE evenement_deroule (
    evenement_id BIGINT NOT NULL REFERENCES evenement (id) ON DELETE CASCADE,
    ordre INTEGER NOT NULL CHECK (ordre >= 0),
    heure TIME,
    titre VARCHAR(150) NOT NULL CHECK (length(trim(titre)) > 0),
    texte VARCHAR(500),
    PRIMARY KEY (evenement_id, ordre)
);
-- 3. Inscriptions : une seule par personne et par événement
CREATE TABLE inscription_evenement (
    evenement_id BIGINT NOT NULL REFERENCES evenement (id) ON DELETE CASCADE,
    utilisateur_id BIGINT NOT NULL REFERENCES utilisateur (id) ON DELETE CASCADE,
    date_inscription TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (evenement_id, utilisateur_id)
);
-- « Mes inscriptions »
CREATE INDEX idx_inscription_evenement_utilisateur ON inscription_evenement (utilisateur_id);
