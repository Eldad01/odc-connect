-- V19 : lot 14, étape B (prototype)
--   1. Publications : deux nouvelles pièces jointes, une vidéo (lien https, durée
--      facultative) et un fichier PDF (10 Mo au plus). Toujours une seule pièce
--      jointe par publication (le sondage, dans sa propre table, est contrôlé par l'API).
--   2. Groupes : bannière (JPG, PNG ou WebP, 5 Mo au plus), vidéo de présentation
--      (lien https, durée, auteur) et galerie de photos avec légende.
-- Les fichiers sont sur le disque (app.publications.dossier et app.groupes.dossier),
-- sous un nom aléatoire ; la base ne garde que leurs informations.

-- 1. Publications
ALTER TABLE publication
    ADD COLUMN video_url VARCHAR(500),
    ADD COLUMN video_duree_minutes INTEGER CHECK (video_duree_minutes BETWEEN 1 AND 1440),
    ADD COLUMN fichier_nom_origine VARCHAR(255),
    ADD COLUMN fichier_taille BIGINT CHECK (
        fichier_taille > 0
        AND fichier_taille <= 10485760 -- 10 Mo
    ),
    ADD COLUMN fichier_emplacement VARCHAR(255),
    ADD CONSTRAINT ck_publication_video_duree CHECK (video_duree_minutes IS NULL OR video_url IS NOT NULL),
    ADD CONSTRAINT ck_publication_fichier_complet CHECK (
        (fichier_emplacement IS NULL AND fichier_taille IS NULL AND fichier_nom_origine IS NULL)
        OR (fichier_emplacement IS NOT NULL AND fichier_taille IS NOT NULL AND fichier_nom_origine IS NOT NULL)
    ),
    ADD CONSTRAINT ck_publication_une_seule_piece_jointe CHECK (
        num_nonnulls(lien, image_emplacement, video_url, fichier_emplacement) <= 1
    );

-- 2. Groupes : bannière et vidéo de présentation
--    L'auteur de la vidéo est un membre du groupe ; s'il quitte le groupe (l'API
--    le retire) ou si son compte est supprimé (ON DELETE SET NULL), l'auteur devient vide.
ALTER TABLE groupe
    ADD COLUMN banniere_nom_origine VARCHAR(255),
    ADD COLUMN banniere_type VARCHAR(4) CHECK (banniere_type IN ('JPG', 'PNG', 'WEBP')),
    ADD COLUMN banniere_taille BIGINT CHECK (
        banniere_taille > 0
        AND banniere_taille <= 5242880 -- 5 Mo
    ),
    ADD COLUMN banniere_emplacement VARCHAR(255),
    ADD COLUMN video_url VARCHAR(500),
    ADD COLUMN video_duree_minutes INTEGER CHECK (video_duree_minutes BETWEEN 1 AND 1440),
    ADD COLUMN video_auteur_id BIGINT REFERENCES utilisateur (id) ON DELETE SET NULL,
    ADD CONSTRAINT ck_groupe_banniere_complete CHECK (
        (banniere_emplacement IS NULL AND banniere_type IS NULL AND banniere_taille IS NULL
            AND banniere_nom_origine IS NULL)
        OR (banniere_emplacement IS NOT NULL AND banniere_type IS NOT NULL AND banniere_taille IS NOT NULL
            AND banniere_nom_origine IS NOT NULL)
    ),
    ADD CONSTRAINT ck_groupe_video CHECK (
        video_url IS NOT NULL OR (video_duree_minutes IS NULL AND video_auteur_id IS NULL)
    );

CREATE INDEX idx_groupe_video_auteur ON groupe (video_auteur_id) WHERE video_auteur_id IS NOT NULL;

-- 3. Galerie de photos d'un groupe (30 au plus, contrôlé par l'API sur le groupe verrouillé)
CREATE TABLE photo_groupe (
    id BIGSERIAL PRIMARY KEY,
    groupe_id BIGINT NOT NULL REFERENCES groupe (id) ON DELETE CASCADE,
    legende VARCHAR(150),
    nom_origine VARCHAR(255) NOT NULL,
    type VARCHAR(4) NOT NULL CHECK (type IN ('JPG', 'PNG', 'WEBP')),
    taille BIGINT NOT NULL CHECK (
        taille > 0
        AND taille <= 5242880 -- 5 Mo
    ),
    emplacement VARCHAR(255) NOT NULL UNIQUE,
    ajoutee_par_id BIGINT REFERENCES utilisateur (id) ON DELETE SET NULL,
    date_ajout TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_photo_groupe_groupe ON photo_groupe (groupe_id, date_ajout DESC, id DESC);
