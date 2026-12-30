-- V8 : profil enrichi (bio, ville, pays, téléphone). Tous facultatifs : les
--      comptes existants n'en ont pas.
ALTER TABLE utilisateur
ADD COLUMN bio VARCHAR(500),
    ADD COLUMN ville VARCHAR(100),
    ADD COLUMN pays VARCHAR(100),
    ADD COLUMN telephone VARCHAR(16) CHECK (telephone ~ '^\+?[0-9]{8,15}$');
-- Un numéro n'appartient qu'à un seul compte ; plusieurs comptes peuvent ne pas en avoir
CREATE UNIQUE INDEX uk_utilisateur_telephone ON utilisateur (telephone)
WHERE telephone IS NOT NULL;
