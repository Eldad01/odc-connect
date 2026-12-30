-- V11 : fil de la communauté, étape A (publications, catégories, j'aime et signets).
-- 1. Catégories des publications ; « Annonces ODC » est réservée aux administrateurs
CREATE TABLE categorie_publication (
    id BIGSERIAL PRIMARY KEY,
    libelle VARCHAR(60) NOT NULL CHECK (length(trim(libelle)) > 0),
    ordre INTEGER NOT NULL DEFAULT 0,
    reservee_admin BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_categorie_publication_libelle ON categorie_publication (lower(libelle));
INSERT INTO categorie_publication (libelle, ordre, reservee_admin)
VALUES ('Annonces ODC', 1, TRUE),
    ('Entraide', 2, FALSE),
    ('Victoires', 3, FALSE),
    ('Question', 4, FALSE),
    ('Ressource', 5, FALSE);
-- 2. Publications : d'un groupe, ou de toute la communauté si groupe_id est vide.
--    Une seule pièce jointe : une image ou un lien (le sondage viendra avec V12).
CREATE TABLE publication (
    id BIGSERIAL PRIMARY KEY,
    auteur_id BIGINT NOT NULL REFERENCES utilisateur (id) ON DELETE CASCADE,
    groupe_id BIGINT REFERENCES groupe (id),
    categorie_id BIGINT NOT NULL REFERENCES categorie_publication (id),
    titre VARCHAR(150),
    texte VARCHAR(5000) NOT NULL CHECK (length(trim(texte)) > 0),
    lien VARCHAR(500),
    image_nom_origine VARCHAR(255),
    image_type VARCHAR(4) CHECK (image_type IN ('JPG', 'PNG', 'WEBP')),
    image_taille BIGINT CHECK (
        image_taille > 0
        AND image_taille <= 5242880 -- 5 Mo
    ),
    image_emplacement VARCHAR(255),
    date_creation TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    date_modification TIMESTAMP,
    CONSTRAINT ck_publication_image_complete CHECK (
        (
            image_emplacement IS NULL
            AND image_type IS NULL
            AND image_taille IS NULL
            AND image_nom_origine IS NULL
        )
        OR (
            image_emplacement IS NOT NULL
            AND image_type IS NOT NULL
            AND image_taille IS NOT NULL
            AND image_nom_origine IS NOT NULL
        )
    ),
    CONSTRAINT ck_publication_une_piece_jointe CHECK (lien IS NULL OR image_emplacement IS NULL)
);
-- Fil d'un groupe ou de la communauté, contributions d'un membre, compteurs par catégorie
CREATE INDEX idx_publication_groupe ON publication (groupe_id, date_creation DESC);
CREATE INDEX idx_publication_auteur ON publication (auteur_id, date_creation DESC);
CREATE INDEX idx_publication_categorie ON publication (categorie_id);
-- 3. « J'aime » : un seul par membre et par publication
CREATE TABLE reaction_publication (
    publication_id BIGINT NOT NULL REFERENCES publication (id) ON DELETE CASCADE,
    utilisateur_id BIGINT NOT NULL REFERENCES utilisateur (id) ON DELETE CASCADE,
    date_reaction TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (publication_id, utilisateur_id)
);
-- 4. Publications enregistrées (signets) : une seule ligne par membre et par publication
CREATE TABLE publication_enregistree (
    publication_id BIGINT NOT NULL REFERENCES publication (id) ON DELETE CASCADE,
    utilisateur_id BIGINT NOT NULL REFERENCES utilisateur (id) ON DELETE CASCADE,
    date_enregistrement TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (publication_id, utilisateur_id)
);
CREATE INDEX idx_publication_enregistree_utilisateur ON publication_enregistree (utilisateur_id, date_enregistrement DESC);
