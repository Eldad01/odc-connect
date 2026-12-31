-- V12 : fil de la communauté, étape B (commentaires, sondages, mentions).
--       Supprimer une publication supprime tout ce qui en dépend (ON DELETE CASCADE).
-- 1. Commentaires : principaux (parent_id vide) ou réponses (un seul niveau).
--    Un commentaire principal supprimé qui a des réponses garde sa place (supprime_le rempli).
CREATE TABLE commentaire (
    id BIGSERIAL PRIMARY KEY,
    publication_id BIGINT NOT NULL REFERENCES publication (id) ON DELETE CASCADE,
    auteur_id BIGINT NOT NULL REFERENCES utilisateur (id) ON DELETE CASCADE,
    parent_id BIGINT REFERENCES commentaire (id) ON DELETE CASCADE,
    texte VARCHAR(2000) NOT NULL CHECK (length(trim(texte)) > 0),
    date_creation TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    supprime_le TIMESTAMP
);
-- Commentaires principaux d'une publication, réponses d'un commentaire
CREATE INDEX idx_commentaire_publication ON commentaire (publication_id, date_creation DESC);
CREATE INDEX idx_commentaire_parent ON commentaire (parent_id, date_creation DESC);
-- 2. « J'aime » sur un commentaire : un seul par membre
CREATE TABLE reaction_commentaire (
    commentaire_id BIGINT NOT NULL REFERENCES commentaire (id) ON DELETE CASCADE,
    utilisateur_id BIGINT NOT NULL REFERENCES utilisateur (id) ON DELETE CASCADE,
    date_reaction TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (commentaire_id, utilisateur_id)
);
-- 3. Sondage : pièce jointe d'une publication (un seul par publication), 2 à 5 options
CREATE TABLE sondage (
    publication_id BIGINT PRIMARY KEY REFERENCES publication (id) ON DELETE CASCADE,
    question VARCHAR(200) NOT NULL CHECK (length(trim(question)) > 0),
    duree_jours INTEGER NOT NULL CHECK (duree_jours IN (3, 7, 14)),
    date_fin TIMESTAMP NOT NULL
);
-- « Sondage en cours » : sondages encore ouverts
CREATE INDEX idx_sondage_fin ON sondage (date_fin);
CREATE TABLE option_sondage (
    id BIGSERIAL PRIMARY KEY,
    publication_id BIGINT NOT NULL REFERENCES sondage (publication_id) ON DELETE CASCADE,
    ordre INTEGER NOT NULL CHECK (ordre >= 0),
    libelle VARCHAR(100) NOT NULL CHECK (length(trim(libelle)) > 0),
    CONSTRAINT uk_option_sondage_ordre UNIQUE (publication_id, ordre)
);
-- Un vote par membre et par sondage, modifiable tant que le sondage est ouvert
CREATE TABLE vote_sondage (
    publication_id BIGINT NOT NULL REFERENCES sondage (publication_id) ON DELETE CASCADE,
    utilisateur_id BIGINT NOT NULL REFERENCES utilisateur (id) ON DELETE CASCADE,
    option_id BIGINT NOT NULL REFERENCES option_sondage (id) ON DELETE CASCADE,
    date_vote TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (publication_id, utilisateur_id)
);
CREATE INDEX idx_vote_sondage_option ON vote_sondage (option_id);
-- 4. Mentions dans une publication ou un commentaire
CREATE TABLE mention_publication (
    publication_id BIGINT NOT NULL REFERENCES publication (id) ON DELETE CASCADE,
    utilisateur_id BIGINT NOT NULL REFERENCES utilisateur (id) ON DELETE CASCADE,
    PRIMARY KEY (publication_id, utilisateur_id)
);
CREATE TABLE mention_commentaire (
    commentaire_id BIGINT NOT NULL REFERENCES commentaire (id) ON DELETE CASCADE,
    utilisateur_id BIGINT NOT NULL REFERENCES utilisateur (id) ON DELETE CASCADE,
    PRIMARY KEY (commentaire_id, utilisateur_id)
);
CREATE INDEX idx_mention_publication_utilisateur ON mention_publication (utilisateur_id);
CREATE INDEX idx_mention_commentaire_utilisateur ON mention_commentaire (utilisateur_id);
