-- V5 : messagerie, annuaire (statut en ligne), partage de position, signalements
--      et notifications lues (fonctionnalités version 2 du 24/12).
-- 1. Utilisateur : dernière activité (statut « en ligne ») et choix de la confirmation de lecture
ALTER TABLE utilisateur
ADD COLUMN derniere_activite TIMESTAMP,
    ADD COLUMN confirmation_lecture BOOLEAN NOT NULL DEFAULT TRUE;
-- 2. Conversations : une par formation (GROUPE) ou une par paire de personnes (PRIVEE)
CREATE TABLE conversation (
    id BIGSERIAL PRIMARY KEY,
    type VARCHAR(10) NOT NULL CHECK (type IN ('PRIVEE', 'GROUPE')),
    formation_id BIGINT UNIQUE REFERENCES formation (id) ON DELETE CASCADE,
    utilisateur_a_id BIGINT REFERENCES utilisateur (id) ON DELETE CASCADE,
    utilisateur_b_id BIGINT REFERENCES utilisateur (id) ON DELETE CASCADE,
    date_creation TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_conversation_type CHECK (
        (
            type = 'GROUPE'
            AND formation_id IS NOT NULL
            AND utilisateur_a_id IS NULL
            AND utilisateur_b_id IS NULL
        )
        OR (
            type = 'PRIVEE'
            AND formation_id IS NULL
            AND utilisateur_a_id IS NOT NULL
            AND utilisateur_b_id IS NOT NULL
            AND utilisateur_a_id < utilisateur_b_id
        )
    ),
    CONSTRAINT uk_conversation_privee UNIQUE (utilisateur_a_id, utilisateur_b_id)
);
-- 3. Messages en texte ; un message supprimé par la modération est gardé, mais marqué supprimé
CREATE TABLE message (
    id BIGSERIAL PRIMARY KEY,
    conversation_id BIGINT NOT NULL REFERENCES conversation (id) ON DELETE CASCADE,
    expediteur_id BIGINT NOT NULL REFERENCES utilisateur (id) ON DELETE CASCADE,
    contenu VARCHAR(2000) NOT NULL CHECK (length(trim(contenu)) > 0),
    date_envoi TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    epingle BOOLEAN NOT NULL DEFAULT FALSE,
    supprime_le TIMESTAMP,
    supprime_par_id BIGINT REFERENCES utilisateur (id) ON DELETE
    SET NULL
);
-- 4. Ce que chaque personne a lu dans chaque conversation (non lus et confirmations de lecture)
CREATE TABLE lecture_conversation (
    conversation_id BIGINT NOT NULL REFERENCES conversation (id) ON DELETE CASCADE,
    utilisateur_id BIGINT NOT NULL REFERENCES utilisateur (id) ON DELETE CASCADE,
    dernier_message_lu_id BIGINT,
    date_lecture TIMESTAMP,
    PRIMARY KEY (conversation_id, utilisateur_id)
);
-- 5. Demandes de contact entre participants de formations différentes
CREATE TABLE demande_contact (
    id BIGSERIAL PRIMARY KEY,
    demandeur_id BIGINT NOT NULL REFERENCES utilisateur (id) ON DELETE CASCADE,
    destinataire_id BIGINT NOT NULL REFERENCES utilisateur (id) ON DELETE CASCADE,
    statut VARCHAR(10) NOT NULL DEFAULT 'EN_ATTENTE' CHECK (statut IN ('EN_ATTENTE', 'ACCEPTEE', 'REFUSEE')),
    date_demande TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    date_reponse TIMESTAMP,
    CONSTRAINT ck_demande_distincts CHECK (demandeur_id <> destinataire_id),
    CONSTRAINT uk_demande_contact UNIQUE (demandeur_id, destinataire_id)
);
-- 6. Partage de position : une ligne = partage actif ; aucune ligne = mode fantôme ; aucun historique
CREATE TABLE partage_position (
    utilisateur_id BIGINT PRIMARY KEY REFERENCES utilisateur (id) ON DELETE CASCADE,
    visibilite VARCHAR(10) NOT NULL CHECK (visibilite IN ('CONTACTS', 'CHOISIS', 'TOUS')),
    latitude DOUBLE PRECISION CHECK (
        latitude BETWEEN -90 AND 90
    ),
    longitude DOUBLE PRECISION CHECK (
        longitude BETWEEN -180 AND 180
    ),
    precision_metres INTEGER CHECK (precision_metres >= 0),
    date_position TIMESTAMP,
    date_debut TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    date_fin TIMESTAMP,
    CONSTRAINT ck_position_complete CHECK (
        (
            latitude IS NULL
            AND longitude IS NULL
            AND date_position IS NULL
        )
        OR (
            latitude IS NOT NULL
            AND longitude IS NOT NULL
            AND date_position IS NOT NULL
        )
    ),
    CONSTRAINT ck_position_fin CHECK (
        date_fin IS NULL
        OR date_fin > date_debut
    )
);
CREATE TABLE partage_position_destinataire (
    utilisateur_id BIGINT NOT NULL REFERENCES partage_position (utilisateur_id) ON DELETE CASCADE,
    destinataire_id BIGINT NOT NULL REFERENCES utilisateur (id) ON DELETE CASCADE,
    PRIMARY KEY (utilisateur_id, destinataire_id),
    CONSTRAINT ck_destinataire_distinct CHECK (utilisateur_id <> destinataire_id)
);
-- 7. Signalements d'un message ou d'un membre
CREATE TABLE signalement (
    id BIGSERIAL PRIMARY KEY,
    auteur_id BIGINT NOT NULL REFERENCES utilisateur (id) ON DELETE CASCADE,
    message_id BIGINT REFERENCES message (id) ON DELETE CASCADE,
    membre_id BIGINT REFERENCES utilisateur (id) ON DELETE CASCADE,
    motif VARCHAR(500) NOT NULL CHECK (length(trim(motif)) > 0),
    statut VARCHAR(10) NOT NULL DEFAULT 'OUVERT' CHECK (statut IN ('OUVERT', 'TRAITE')),
    date_signalement TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    traite_par_id BIGINT REFERENCES utilisateur (id) ON DELETE
    SET NULL,
        date_traitement TIMESTAMP,
        CONSTRAINT ck_signalement_cible CHECK ((message_id IS NULL) <> (membre_id IS NULL))
);
-- 8. Notifications : lues ou non, et nouveaux types liés à la messagerie
ALTER TABLE notification
ADD COLUMN lue BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN utilisateur_lie_id BIGINT REFERENCES utilisateur (id) ON DELETE CASCADE,
    ADD COLUMN conversation_id BIGINT REFERENCES conversation (id) ON DELETE CASCADE,
    ALTER COLUMN offre_id DROP NOT NULL;
ALTER TABLE notification DROP CONSTRAINT notification_type_check;
ALTER TABLE notification
ADD CONSTRAINT notification_type_check CHECK (
        type IN (
            'NOUVELLE_OFFRE',
            'RAPPEL',
            'NOUVEAU_MESSAGE',
            'DEMANDE_CONTACT',
            'DEMANDE_ACCEPTEE'
        )
    );
ALTER TABLE notification
ADD CONSTRAINT ck_notification_cible CHECK (
        (
            type IN ('NOUVELLE_OFFRE', 'RAPPEL')
            AND offre_id IS NOT NULL
        )
        OR (
            type NOT IN ('NOUVELLE_OFFRE', 'RAPPEL')
            AND offre_id IS NULL
            AND utilisateur_lie_id IS NOT NULL
        )
    );
-- 9. Index pour les recherches fréquentes
CREATE INDEX idx_message_conversation ON message (conversation_id, id);
CREATE INDEX idx_conversation_b ON conversation (utilisateur_b_id);
CREATE INDEX idx_demande_destinataire ON demande_contact (destinataire_id, statut);
CREATE INDEX idx_position_destinataire ON partage_position_destinataire (destinataire_id);
CREATE INDEX idx_signalement_statut ON signalement (statut, date_signalement);
CREATE INDEX idx_notification_non_lues ON notification (participant_id)
WHERE lue = FALSE;
CREATE INDEX idx_utilisateur_activite ON utilisateur (derniere_activite);