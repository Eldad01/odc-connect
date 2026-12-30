-- V7 : groupes (promotions d'une formation, par exemple « Full Stack 2026 ») et rôles
--      de chaque membre dans un groupe. Les groupes de messagerie (table conversation)
--      ne changent pas.
-- 1. Groupes : une formation peut avoir plusieurs groupes ; l'intitulé est unique,
--    sans tenir compte des majuscules
CREATE TABLE groupe (
    id BIGSERIAL PRIMARY KEY,
    formation_id BIGINT NOT NULL REFERENCES formation (id),
    intitule VARCHAR(150) NOT NULL CHECK (length(trim(intitule)) > 0),
    description VARCHAR(1000),
    date_creation TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX uk_groupe_intitule ON groupe (lower(intitule));
CREATE INDEX idx_groupe_formation ON groupe (formation_id);
-- 2. Membres d'un groupe et leur rôle ; une personne n'est membre qu'une fois d'un groupe
CREATE TABLE membre_groupe (
    groupe_id BIGINT NOT NULL REFERENCES groupe (id) ON DELETE CASCADE,
    utilisateur_id BIGINT NOT NULL REFERENCES utilisateur (id) ON DELETE CASCADE,
    role VARCHAR(20) NOT NULL CHECK (
        role IN ('MEMBRE', 'MODERATEUR', 'FORMATEUR', 'FORMATEUR_REFERENT', 'INTERVENANT')
    ),
    date_adhesion TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (groupe_id, utilisateur_id)
);
-- « Mes groupes » : les groupes d'un utilisateur
CREATE INDEX idx_membre_groupe_utilisateur ON membre_groupe (utilisateur_id);
-- Membres d'un groupe filtrés par rôle (liste des membres, encadrement du détail)
CREATE INDEX idx_membre_groupe_role ON membre_groupe (groupe_id, role);
