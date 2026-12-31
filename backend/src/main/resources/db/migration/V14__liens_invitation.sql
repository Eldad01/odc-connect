-- V14 : liens d'invitation (inscription publique par lien) et acceptation de la charte.
--       L'invitation par e-mail (US 01, activation 72 h) ne change pas.
-- 1. Liens d'invitation : seule l'empreinte SHA-256 du jeton est gardée (jamais le jeton),
--    plus ses 3 derniers caractères pour l'affichage (« •••• •a3f »)
CREATE TABLE lien_invitation (
    id BIGSERIAL PRIMARY KEY,
    jeton_hache VARCHAR(64) NOT NULL UNIQUE,
    suffixe VARCHAR(3) NOT NULL,
    groupe_id BIGINT NOT NULL REFERENCES groupe (id) ON DELETE CASCADE,
    statut_formation VARCHAR(20) NOT NULL CHECK (statut_formation IN ('EN_COURS', 'TERMINEE', 'ABANDONNEE')),
    type VARCHAR(12) NOT NULL CHECK (type IN ('INDIVIDUEL', 'CAMPAGNE', 'RECRUTEMENT')),
    date_expiration TIMESTAMP NOT NULL,
    utilisations_max INTEGER CHECK (utilisations_max >= 1), -- vide : sans limite
    utilisations INTEGER NOT NULL DEFAULT 0 CHECK (utilisations >= 0),
    email_invite VARCHAR(255),
    cree_par BIGINT NOT NULL REFERENCES utilisateur (id),
    date_creation TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    revoque_le TIMESTAMP,
    CONSTRAINT ck_lien_invitation_quota CHECK (utilisations_max IS NULL OR utilisations <= utilisations_max),
    CONSTRAINT ck_lien_invitation_duree CHECK (date_expiration <= date_creation + INTERVAL '30 days')
);
-- Liste de l'administrateur, la plus récente d'abord
CREATE INDEX idx_lien_invitation_creation ON lien_invitation (date_creation DESC);
-- 2. Compte : acceptation de la charte et lien d'invitation d'origine
ALTER TABLE utilisateur
ADD COLUMN date_acceptation_charte TIMESTAMP,
    ADD COLUMN lien_invitation_id BIGINT REFERENCES lien_invitation (id) ON DELETE SET NULL;
