-- V16 : demandes d'adhésion à un groupe, motifs de signalement (lot 10).

-- 1. Demandes d'adhésion : une seule EN_ATTENTE par personne et par groupe
CREATE TABLE demande_adhesion (
    id BIGSERIAL PRIMARY KEY,
    groupe_id BIGINT NOT NULL REFERENCES groupe (id) ON DELETE CASCADE,
    utilisateur_id BIGINT NOT NULL REFERENCES utilisateur (id) ON DELETE CASCADE,
    message VARCHAR(500),
    statut VARCHAR(10) NOT NULL DEFAULT 'EN_ATTENTE' CHECK (statut IN ('EN_ATTENTE', 'ACCEPTEE', 'REFUSEE')),
    date_demande TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    traite_par_id BIGINT REFERENCES utilisateur (id) ON DELETE SET NULL,
    date_traitement TIMESTAMP,
    motif_refus VARCHAR(500),
    CONSTRAINT ck_demande_adhesion_traitement CHECK ((statut = 'EN_ATTENTE') = (date_traitement IS NULL))
);
CREATE UNIQUE INDEX uk_demande_adhesion_en_attente ON demande_adhesion (groupe_id, utilisateur_id)
    WHERE statut = 'EN_ATTENTE';
CREATE INDEX idx_demande_adhesion_statut ON demande_adhesion (statut, date_demande);
CREATE INDEX idx_demande_adhesion_utilisateur ON demande_adhesion (utilisateur_id, groupe_id, date_traitement);

-- 2. Signalements : un motif choisi dans une liste ; les anciens (texte libre) deviennent AUTRE
ALTER TABLE signalement ADD COLUMN categorie VARCHAR(20) NOT NULL DEFAULT 'AUTRE'
    CHECK (categorie IN ('PROPOS_DEPLACES', 'HARCELEMENT', 'FAUX_PROFIL', 'SPAM', 'CONTENU_ILLEGAL', 'AUTRE'));
CREATE INDEX idx_signalement_message_ouvert ON signalement (message_id) WHERE statut = 'OUVERT';
CREATE INDEX idx_signalement_membre_ouvert ON signalement (membre_id) WHERE statut = 'OUVERT';

-- 3. Notifications : réponse à une demande d'adhésion
ALTER TABLE notification ADD COLUMN demande_adhesion_id BIGINT REFERENCES demande_adhesion (id) ON DELETE CASCADE;
CREATE INDEX idx_notification_demande_adhesion ON notification (demande_adhesion_id)
    WHERE demande_adhesion_id IS NOT NULL;

ALTER TABLE notification DROP CONSTRAINT notification_type_check;
ALTER TABLE notification ADD CONSTRAINT notification_type_check CHECK (
    type IN (
        'NOUVELLE_OFFRE', 'RAPPEL',
        'NOUVEAU_MESSAGE', 'DEMANDE_CONTACT', 'DEMANDE_ACCEPTEE',
        'COMMENTAIRE', 'MENTION', 'NOUVELLE_PUBLICATION',
        'NOUVEL_EVENEMENT', 'RAPPEL_EVENEMENT', 'INSCRIPTION_EVENEMENT', 'EVENEMENT_MODIFIE', 'EVENEMENT_ANNULE',
        'SIGNALEMENT_TRAITE',
        'ADHESION_ACCEPTEE', 'ADHESION_REFUSEE'
    )
);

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
    OR (type IN ('ADHESION_ACCEPTEE', 'ADHESION_REFUSEE')
        AND offre_id IS NULL AND demande_adhesion_id IS NOT NULL AND groupe_id IS NOT NULL)
);
