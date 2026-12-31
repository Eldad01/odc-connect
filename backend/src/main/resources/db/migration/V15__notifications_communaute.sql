-- V15 : notifications de la communauté (lot 9) : commentaires, mentions,
-- événements, publications et signalements, préférences, rappels d'événement.

-- 1. Nouveaux types : la colonne passe à 30 caractères (INSCRIPTION_EVENEMENT en fait 21)
ALTER TABLE notification ALTER COLUMN type TYPE VARCHAR(30);
ALTER TABLE notification DROP CONSTRAINT notification_type_check;
ALTER TABLE notification ADD CONSTRAINT notification_type_check CHECK (
    type IN (
        'NOUVELLE_OFFRE', 'RAPPEL',
        'NOUVEAU_MESSAGE', 'DEMANDE_CONTACT', 'DEMANDE_ACCEPTEE',
        'COMMENTAIRE', 'MENTION', 'NOUVELLE_PUBLICATION',
        'NOUVEL_EVENEMENT', 'RAPPEL_EVENEMENT', 'INSCRIPTION_EVENEMENT', 'EVENEMENT_MODIFIE', 'EVENEMENT_ANNULE',
        'SIGNALEMENT_TRAITE'
    )
);

-- 2. Ce que concerne la notification. Une publication, un commentaire ou un
-- groupe supprimés emportent leurs notifications ; un événement supprimé
-- laisse les siennes (EVENEMENT_ANNULE), avec la copie de son titre.
ALTER TABLE notification
    ADD COLUMN groupe_id BIGINT REFERENCES groupe (id) ON DELETE CASCADE,
    ADD COLUMN publication_id BIGINT REFERENCES publication (id) ON DELETE CASCADE,
    ADD COLUMN commentaire_id BIGINT REFERENCES commentaire (id) ON DELETE CASCADE,
    ADD COLUMN evenement_id BIGINT REFERENCES evenement (id) ON DELETE SET NULL,
    ADD COLUMN signalement_id BIGINT REFERENCES signalement (id) ON DELETE CASCADE,
    ADD COLUMN titre VARCHAR(200);

ALTER TABLE notification DROP CONSTRAINT ck_notification_cible;
ALTER TABLE notification ADD CONSTRAINT ck_notification_cible CHECK (
    (type IN ('NOUVELLE_OFFRE', 'RAPPEL') AND offre_id IS NOT NULL)
    OR (type IN ('NOUVEAU_MESSAGE', 'DEMANDE_CONTACT', 'DEMANDE_ACCEPTEE')
        AND offre_id IS NULL AND utilisateur_lie_id IS NOT NULL)
    OR (type IN ('COMMENTAIRE', 'MENTION', 'NOUVELLE_PUBLICATION')
        AND offre_id IS NULL AND utilisateur_lie_id IS NOT NULL AND publication_id IS NOT NULL)
    OR (type IN ('NOUVEL_EVENEMENT', 'RAPPEL_EVENEMENT', 'INSCRIPTION_EVENEMENT', 'EVENEMENT_MODIFIE', 'EVENEMENT_ANNULE')
        AND offre_id IS NULL AND titre IS NOT NULL)
    OR (type = 'SIGNALEMENT_TRAITE' AND offre_id IS NULL AND signalement_id IS NOT NULL)
);

-- Suppressions en cascade et filtre par catégorie du centre de notifications
CREATE INDEX idx_notification_groupe ON notification (groupe_id) WHERE groupe_id IS NOT NULL;
CREATE INDEX idx_notification_publication ON notification (publication_id) WHERE publication_id IS NOT NULL;
CREATE INDEX idx_notification_commentaire ON notification (commentaire_id) WHERE commentaire_id IS NOT NULL;
CREATE INDEX idx_notification_evenement ON notification (evenement_id) WHERE evenement_id IS NOT NULL;
CREATE INDEX idx_notification_signalement ON notification (signalement_id) WHERE signalement_id IS NOT NULL;
CREATE INDEX idx_notification_type ON notification (participant_id, type, date_envoi DESC);

-- 3. Préférences (écrans D15 et D08). Nouvelles publications de mes groupes : coupé par défaut.
ALTER TABLE parametres_notification
    ADD COLUMN commentaires BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN mentions BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN messages_prives BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN evenements BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN publications_groupes BOOLEAN NOT NULL DEFAULT FALSE;

-- 4. Rappel d'événement (24 h avant) : rempli à l'envoi, ou dès l'inscription
-- si elle est faite moins de 24 h avant le début. Un seul rappel par inscription.
ALTER TABLE inscription_evenement ADD COLUMN rappel_envoye_le TIMESTAMP;
CREATE INDEX idx_inscription_evenement_rappel ON inscription_evenement (evenement_id)
    WHERE rappel_envoye_le IS NULL;
