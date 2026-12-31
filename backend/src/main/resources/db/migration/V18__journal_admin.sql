-- V18 : journal des actions des administrateurs (lot 11 bis). Une ligne par
-- action réussie, écrite dans la même transaction que l'action.
-- admin_id : la ligne reste si le compte est supprimé (SET NULL).
-- cible_id : sans clé étrangère, la cible peut avoir été supprimée.
-- detail : JSON court, sans donnée personnelle (seulement nombres, booléens et codes).
CREATE TABLE journal_admin (
    id BIGSERIAL PRIMARY KEY,
    admin_id BIGINT REFERENCES utilisateur (id) ON DELETE SET NULL,
    action VARCHAR(40) NOT NULL,
    type_cible VARCHAR(30) NOT NULL,
    cible_id BIGINT,
    date_action TIMESTAMP NOT NULL,
    detail JSONB NOT NULL DEFAULT '{}'::jsonb,
    CONSTRAINT ck_journal_admin_detail CHECK (length(detail::text) <= 500)
);

-- Tri par date (le plus récent d'abord) et filtres par admin, action et type de cible.
CREATE INDEX idx_journal_admin_date ON journal_admin (date_action DESC, id DESC);
CREATE INDEX idx_journal_admin_admin ON journal_admin (admin_id, date_action DESC);
CREATE INDEX idx_journal_admin_action ON journal_admin (action, date_action DESC);
CREATE INDEX idx_journal_admin_type ON journal_admin (type_cible, date_action DESC);
