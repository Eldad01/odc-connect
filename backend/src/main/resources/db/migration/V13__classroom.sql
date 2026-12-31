-- V13 : Classroom. Un parcours par groupe, des modules ordonnés, des ressources
--       (vidéo hébergée ailleurs, PDF ou lien) et la progression de chaque membre.
--       Supprimer le parcours supprime ses modules, ressources et la progression (ON DELETE CASCADE).
-- 1. Parcours d'un groupe (un seul) ; le groupe ne peut pas être supprimé tant qu'il existe
CREATE TABLE parcours_groupe (
    groupe_id BIGINT PRIMARY KEY REFERENCES groupe (id),
    titre VARCHAR(150) NOT NULL CHECK (length(trim(titre)) > 0),
    description VARCHAR(2000),
    date_creation TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
-- 2. Modules du parcours, dans l'ordre
CREATE TABLE module_classroom (
    id BIGSERIAL PRIMARY KEY,
    groupe_id BIGINT NOT NULL REFERENCES parcours_groupe (groupe_id) ON DELETE CASCADE,
    ordre INTEGER NOT NULL CHECK (ordre >= 0),
    titre VARCHAR(150) NOT NULL CHECK (length(trim(titre)) > 0)
);
CREATE INDEX idx_module_classroom_groupe ON module_classroom (groupe_id, ordre);
-- 3. Ressources d'un module : une vidéo ou un lien a une adresse (https), un PDF a un fichier
CREATE TABLE ressource (
    id BIGSERIAL PRIMARY KEY,
    module_id BIGINT NOT NULL REFERENCES module_classroom (id) ON DELETE CASCADE,
    ordre INTEGER NOT NULL CHECK (ordre >= 0),
    type VARCHAR(5) NOT NULL CHECK (type IN ('VIDEO', 'PDF', 'LIEN')),
    titre VARCHAR(150) NOT NULL CHECK (length(trim(titre)) > 0),
    description VARCHAR(2000),
    url VARCHAR(500),
    duree_minutes INTEGER CHECK (duree_minutes >= 1),
    pages INTEGER CHECK (pages >= 1),
    pdf_nom_origine VARCHAR(255),
    pdf_taille BIGINT CHECK (
        pdf_taille > 0
        AND pdf_taille <= 10485760 -- 10 Mo
    ),
    pdf_emplacement VARCHAR(255),
    date_ajout TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_ressource_contenu CHECK (
        (type IN ('VIDEO', 'LIEN') AND url IS NOT NULL AND pdf_emplacement IS NULL)
        OR (type = 'PDF' AND pdf_emplacement IS NOT NULL AND pdf_nom_origine IS NOT NULL AND pdf_taille IS NOT NULL)
    )
);
CREATE INDEX idx_ressource_module ON ressource (module_id, ordre);
CREATE INDEX idx_ressource_date_ajout ON ressource (date_ajout DESC);
-- 4. Ressources terminées : une ligne par membre et par ressource
CREATE TABLE ressource_terminee (
    ressource_id BIGINT NOT NULL REFERENCES ressource (id) ON DELETE CASCADE,
    utilisateur_id BIGINT NOT NULL REFERENCES utilisateur (id) ON DELETE CASCADE,
    date_terminee TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (ressource_id, utilisateur_id)
);
CREATE INDEX idx_ressource_terminee_utilisateur ON ressource_terminee (utilisateur_id);
