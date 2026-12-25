-- =====================================================================================
-- Remplissage de la base de TEST DE CHARGE odc_charge (issue #34).
--
-- A lancer APRES le premier démarrage de l'API (Flyway a créé le schéma V1 à V5) :
--   docker exec odc-charge-db sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -f /donnees/remplir.sql'
--
-- Le script s'arrête avec une erreur si la base courante ne s'appelle pas odc_charge, si le
-- schéma n'est pas encore créé ou si la base est déjà remplie. Tout se fait dans une seule
-- transaction : en cas d'erreur, rien n'est écrit. Tout est calculé par PostgreSQL
-- (generate_series), sans boucle côté client.
--
-- Comptes de test (tous ACTIF, même mot de passe : ChargeOdc2026!) :
--   participant1@charge.odc ... participant50000@charge.odc
--   admin1@charge.odc ... admin5@charge.odc
--
-- Règles de construction (utiles pour lire les résultats) :
--   participant n°i : 1re formation n° ((i-1) % 200) + 1 ; 15 % ont une 2e formation
--   conversations privées : participants i et i+200 (même formation) pour i = 1..19 500,
--                           et 500 conversations administrateur - participant
--   partages de position : participants 1 à 2 000
-- =====================================================================================

\set ON_ERROR_STOP on
\timing on

-- 1. Garde-fous ------------------------------------------------------------------------
DO $$
BEGIN
    IF current_database() <> 'odc_charge' THEN
        RAISE EXCEPTION 'remplir.sql refuse de s''exécuter sur la base « % » : il ne remplit que odc_charge.',
            current_database();
    END IF;
    IF to_regclass('flyway_schema_history') IS NULL THEN
        RAISE EXCEPTION 'Schéma absent : démarrer d''abord l''API pour que Flyway crée les tables.';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM flyway_schema_history WHERE version = '5' AND success) THEN
        RAISE EXCEPTION 'La migration V5 n''est pas appliquée : attendre la fin du démarrage de l''API.';
    END IF;
    IF EXISTS (SELECT 1 FROM formation) OR EXISTS (SELECT 1 FROM offre)
            OR EXISTS (SELECT 1 FROM utilisateur WHERE email LIKE '%@charge.odc') THEN
        RAISE EXCEPTION 'La base odc_charge est déjà remplie : la recréer avant de relancer ce script.';
    END IF;
END $$;

BEGIN;

-- Empreinte BCrypt (coût 12) du mot de passe commun « ChargeOdc2026! », calculée une seule fois.
CREATE TEMP TABLE reglages AS
SELECT '$2a$12$IvRGDlK3M9/HgCuNoIR5cOQHjIXUXmNBfJL.clGazKABuUGTgRevW'::varchar AS empreinte,
       LOCALTIMESTAMP(0) AS maintenant;

-- 2. Formations : 20 domaines x 10 cohortes = 200 ------------------------------------------
INSERT INTO formation (intitule)
SELECT format('%s - Cohorte %s',
              (ARRAY['Développement web', 'Développement mobile', 'Data science', 'Cybersécurité',
                     'Cloud et DevOps', 'Marketing digital', 'Design UX/UI', 'Réseaux et télécoms',
                     'Intelligence artificielle', 'Entrepreneuriat numérique', 'Robotique',
                     'Fabrication numérique et impression 3D', 'E-commerce', 'Gestion de projet agile',
                     'Community management', 'Bureautique avancée', 'Comptabilité numérique',
                     'Électronique embarquée', 'Création de contenu', 'Initiation au code'])[d],
              2016 + c)
FROM generate_series(1, 20) d, generate_series(1, 10) c
ORDER BY d, c;

CREATE TEMP TABLE f AS SELECT row_number() OVER (ORDER BY id) AS num, id FROM formation;
CREATE UNIQUE INDEX ON f (num);

-- 3. Comptes : 5 administrateurs et 50 000 participants ------------------------------------
INSERT INTO utilisateur (nom, prenom, email, mot_de_passe, role, statut, date_creation,
                         derniere_activite, confirmation_lecture)
SELECT 'Administrateur', 'Admin ' || a, 'admin' || a || '@charge.odc', r.empreinte, 'ADMIN', 'ACTIF',
       r.maintenant - interval '400 days', r.maintenant - (a || ' hours')::interval, TRUE
FROM generate_series(1, 5) a, reglages r;

INSERT INTO utilisateur (nom, prenom, email, mot_de_passe, role, statut, date_creation,
                         derniere_activite, confirmation_lecture)
SELECT (ARRAY['Ouédraogo', 'Sawadogo', 'Kaboré', 'Compaoré', 'Traoré', 'Zongo', 'Ilboudo', 'Kinda',
              'Ouattara', 'Sanou', 'Barry', 'Diallo', 'Kaboret', 'Nikiéma', 'Tapsoba', 'Yaméogo',
              'Zoungrana', 'Bationo', 'Somé', 'Dabiré', 'Kambou', 'Hien', 'Coulibaly', 'Konaté',
              'Sankara', 'Bambara', 'Ouoba', 'Lompo', 'Thiombiano', 'Simporé'])[1 + i % 30],
       (ARRAY['Awa', 'Ben', 'Kadi', 'Rose', 'Jean', 'Aminata', 'Issa', 'Fatimata', 'Moussa', 'Salif',
              'Mariam', 'Adama', 'Rasmata', 'Paul', 'Pauline', 'Ousmane', 'Alimata', 'Boukary',
              'Clarisse', 'Daouda', 'Estelle', 'Fousseni', 'Germaine', 'Hamidou', 'Irène', 'Jacques',
              'Karim', 'Larissa', 'Mahamadi', 'Nadège', 'Oumarou', 'Prisca', 'Rasmané', 'Sita',
              'Téné', 'Ulrich', 'Valérie', 'Wendkouni', 'Yacouba', 'Zalissa'])[1 + (i / 30) % 40],
       'participant' || i || '@charge.odc', r.empreinte, 'PARTICIPANT', 'ACTIF',
       r.maintenant - ((i % 700) || ' days')::interval,
       CASE WHEN i % 20 = 0 THEN r.maintenant - ((i % 90) || ' seconds')::interval
            ELSE r.maintenant - ((i % 30) || ' days')::interval - ((i % 1440) || ' minutes')::interval END,
       i % 10 <> 0
FROM generate_series(1, 50000) i, reglages r;

CREATE TEMP TABLE a AS
SELECT replace(split_part(email, '@', 1), 'admin', '')::int AS num, id
FROM utilisateur WHERE email LIKE 'admin%@charge.odc';
CREATE UNIQUE INDEX ON a (num);

CREATE TEMP TABLE p AS
SELECT replace(split_part(email, '@', 1), 'participant', '')::int AS num, id
FROM utilisateur WHERE email LIKE 'participant%@charge.odc';
CREATE UNIQUE INDEX ON p (num);

-- 4. Parcours et périodes VALIDE : 1 formation par participant, 15 % en ont une 2e ----------
INSERT INTO parcours (participant_id, formation_id)
SELECT p.id, f.id FROM p JOIN f ON f.num = ((p.num - 1) % 200) + 1
UNION ALL
SELECT p.id, f.id FROM p JOIN f ON f.num = ((p.num - 1 + 37) % 200) + 1
WHERE p.num % 100 < 15;

INSERT INTO periode_parcours (parcours_id, date_debut, date_fin, statut, certificat_obtenu,
                              verification, date_declaration)
SELECT pa.id, DATE '2022-01-03' + (pa.id % 900)::int, DATE '2022-01-03' + (pa.id % 900)::int + 90,
       'TERMINEE', TRUE, 'VALIDE', r.maintenant - ((pa.id % 300) || ' days')::interval
FROM parcours pa, reglages r;

-- 5. Offres : 2 000 (80 % ACTIVE, 10 % CLOTUREE, 10 % EXPIREE), 1 à 5 formations ciblées ---
INSERT INTO offre (titre, organisation, type_contrat, description, competences_requises,
                   contact_candidature, date_publication, date_limite, statut, auteur_id,
                   nombre_consultations)
SELECT format('%s %s', metier, specialite),
       organisation,
       CASE WHEN j % 20 < 8 THEN 'STAGE' WHEN j % 20 < 15 THEN 'EMPLOI'
            WHEN j % 20 < 18 THEN 'FORMATION' ELSE 'AUTRE' END,
       format('%s recrute un(e) %s %s à %s. Missions : %s. Environnement technique : %s. %s',
              organisation, lower(metier), specialite, ville, mission, techno, avantage),
       techno,
       format('recrutement%s@entreprise-charge.bf', j),
       r.maintenant - ((2000 - j) * interval '2 hours'),
       CASE WHEN j % 10 < 8 THEN CASE WHEN j % 4 = 0 THEN NULL
                                      ELSE r.maintenant + ((5 + j % 85) || ' days')::interval END
            WHEN j % 10 = 8 THEN r.maintenant + interval '10 days'
            ELSE r.maintenant - ((1 + j % 30) || ' days')::interval END,
       CASE WHEN j % 10 < 8 THEN 'ACTIVE' WHEN j % 10 = 8 THEN 'CLOTUREE' ELSE 'EXPIREE' END,
       (SELECT id FROM a WHERE a.num = 1 + j % 5),
       (j * 37) % 500
FROM reglages r,
     LATERAL (SELECT j,
        (ARRAY['Développeur', 'Développeuse', 'Analyste', 'Chef de projet', 'Technicien', 'Ingénieur',
               'Assistant', 'Chargé de communication', 'Comptable', 'Designer', 'Formateur',
               'Administrateur', 'Consultant', 'Stagiaire', 'Responsable marketing',
               'Community manager', 'Data analyst', 'Testeur', 'Support informatique',
               'Commercial'])[1 + j % 20] AS metier,
        (ARRAY['Java', 'Python', 'web full stack', 'mobile Android', 'cybersécurité', 'réseau',
               'cloud', 'données', 'marketing digital', 'UX/UI', 'Angular', 'DevOps', 'ERP',
               'énergie solaire', 'e-commerce', 'intelligence artificielle', 'bureautique',
               'électronique', 'santé numérique', 'agritech'])[1 + (j / 20) % 20] AS specialite,
        (ARRAY['Orange Burkina Faso', 'Sonabel', 'Coris Bank', 'Ecobank', 'Moov Africa', 'Onatel',
               'Lonab', 'Société Générale Burkina', 'Faso Soap', 'SN Citec', 'Brakina',
               'Ministère du Numérique', 'Agence Nationale de la Promotion des TIC', 'Jokkolabs',
               'La Fabrique', 'Bureau d''études Sahel', 'Start-up Wendpanga', 'ONG Tin Tua',
               'Université Joseph Ki-Zerbo', 'Clinique du Centre', 'Sofitex', 'Total Énergies',
               'Air Burkina', 'Banque Atlantique', 'Ouaga Lab'])[1 + j % 25] AS organisation,
        (ARRAY['Ouagadougou', 'Bobo-Dioulasso', 'Koudougou', 'Ouahigouya', 'Banfora',
               'télétravail'])[1 + j % 6] AS ville,
        (ARRAY['concevoir et développer de nouvelles fonctionnalités',
               'analyser les besoins des utilisateurs et rédiger les spécifications',
               'assurer la maintenance et le support aux équipes',
               'piloter un projet de transformation numérique',
               'animer les réseaux sociaux et la communication de la marque',
               'sécuriser le système d''information et suivre les incidents',
               'préparer des tableaux de bord et analyser les données clients',
               'former les utilisateurs aux nouveaux outils'])[1 + j % 8] AS mission,
        (ARRAY['Java, Spring Boot et PostgreSQL', 'Python, Django et pandas', 'Angular, TypeScript et Node.js',
               'Kotlin et Android', 'Linux, pare-feu et supervision', 'Cisco, routage et Wi-Fi',
               'AWS, Docker et Kubernetes', 'SQL, Power BI et Excel', 'Google Ads, SEO et Canva',
               'Figma et Adobe XD', 'Git, intégration continue et tests'])[1 + j % 11] AS techno,
        (ARRAY['Poste ouvert aux anciens participants de l''Orange Digital Center.',
               'Rémunération motivante et possibilité d''embauche.',
               'Stage de 6 mois avec indemnité.', 'Formation interne et accompagnement personnalisé.',
               'Équipe jeune et dynamique, horaires flexibles.'])[1 + j % 5] AS avantage
        FROM generate_series(1, 2000) j) o;

CREATE TEMP TABLE o AS
SELECT substring(contact_candidature FROM 'recrutement([0-9]+)@')::int AS num, id, statut, date_publication,
       date_limite
FROM offre;
CREATE UNIQUE INDEX ON o (num);

INSERT INTO offre_formation (offre_id, formation_id)
SELECT o.id, f.id
FROM o, generate_series(0, 4) s, f
WHERE s <= o.num % 5 AND f.num = ((o.num * 13 + s * 41) % 200) + 1;

-- 6. Favoris (30 % des participants, 1 à 5) et candidatures (10 %, 1 à 3) -----------------
INSERT INTO favori (participant_id, offre_id, date_ajout)
SELECT p.id, o.id, r.maintenant - ((p.num % 60) || ' days')::interval
FROM p, generate_series(0, 4) s, o, reglages r
WHERE p.num % 10 < 3 AND s <= p.num % 5 AND o.num = ((p.num * 17 + s * 101) % 2000) + 1;

INSERT INTO candidature (participant_id, offre_id, date_candidature)
SELECT p.id, o.id, r.maintenant - ((p.num % 45) || ' days')::interval
FROM p, generate_series(0, 2) s, o, reglages r
WHERE p.num % 10 = 3 AND s <= p.num % 3 AND o.num = ((p.num * 29 + s * 211) % 2000) + 1;

-- 7. Notifications d'offres : nouvelles offres des 60 derniers jours pour sa formation,
--    rappels pour ses favoris actifs ; environ 80 % déjà lues ---------------------------
INSERT INTO notification (participant_id, offre_id, type, date_envoi, lue)
SELECT DISTINCT pa.participant_id, o.id, 'NOUVELLE_OFFRE', o.date_publication + interval '1 minute',
       (pa.participant_id + o.id) % 5 <> 0
FROM parcours pa
JOIN offre_formation ofo ON ofo.formation_id = pa.formation_id
JOIN o ON o.id = ofo.offre_id
CROSS JOIN reglages r
WHERE o.date_publication > r.maintenant - interval '60 days';

INSERT INTO notification (participant_id, offre_id, type, date_envoi, lue)
SELECT fa.participant_id, fa.offre_id, 'RAPPEL', r.maintenant - interval '3 hours', fa.participant_id % 2 = 0
FROM favori fa JOIN o ON o.id = fa.offre_id CROSS JOIN reglages r
WHERE o.statut = 'ACTIVE' AND o.date_limite IS NOT NULL AND o.date_limite < r.maintenant + interval '15 days';

-- 8. Demandes de contact : 5 000 entre participants de formations différentes -----------
INSERT INTO demande_contact (demandeur_id, destinataire_id, statut, date_demande, date_reponse)
SELECT d.id, de.id,
       (ARRAY['EN_ATTENTE', 'ACCEPTEE', 'REFUSEE', 'ACCEPTEE'])[1 + i % 4],
       r.maintenant - ((1 + i % 60) || ' days')::interval,
       CASE WHEN i % 4 = 0 THEN NULL ELSE r.maintenant - ((i % 60) || ' days')::interval END
FROM generate_series(1, 5000) i
JOIN p d ON d.num = 20000 + i
JOIN p de ON de.num = 26007 + i
CROSS JOIN reglages r;

-- 9. Conversations : 200 groupes (un par formation) et 20 000 conversations privées -------
INSERT INTO conversation (type, formation_id, date_creation)
SELECT 'GROUPE', f.id, r.maintenant - interval '60 days' FROM f, reglages r ORDER BY f.num;

INSERT INTO conversation (type, utilisateur_a_id, utilisateur_b_id, date_creation)
SELECT 'PRIVEE', LEAST(x.id, y.id), GREATEST(x.id, y.id), r.maintenant - interval '45 days'
FROM generate_series(1, 19500) i
JOIN p x ON x.num = i
JOIN p y ON y.num = i + 200
CROSS JOIN reglages r
UNION ALL
SELECT 'PRIVEE', LEAST(ad.id, y.id), GREATEST(ad.id, y.id), r.maintenant - interval '45 days'
FROM generate_series(1, 500) i
JOIN a ad ON ad.num = 1 + i % 5
JOIN p y ON y.num = 30000 + i
CROSS JOIN reglages r;

-- 10. Messages : 1 000 par groupe (200 000) et 15 par conversation privée (300 000) --------
CREATE TEMP TABLE phrases AS
SELECT row_number() OVER () AS num, texte FROM unnest(ARRAY[
    'Bonjour à tous !', 'Quelqu''un a des nouvelles du prochain atelier ?',
    'Merci pour le partage, c''est très utile.', 'Je cherche un stage en développement web, des pistes ?',
    'La nouvelle offre chez Orange a l''air intéressante.', 'Qui participe au hackathon ce week-end ?',
    'Voici le lien vers le support de la dernière session.', 'Bravo à toute la cohorte !',
    'On se retrouve au centre jeudi à 15 h ?', 'Je peux aider ceux qui bloquent sur Angular.',
    'Est-ce que quelqu''un a déjà passé un entretien chez Coris Bank ?',
    'Pensez à mettre à jour votre parcours sur la plateforme.', 'Super, merci beaucoup !',
    'Je partage une offre de stage en marketing digital.', 'Rappel : la date limite est vendredi.',
    'Quelqu''un connaît une bonne formation en cybersécurité ?', 'D''accord, je regarde ça ce soir.',
    'Félicitations pour ton nouveau poste !', 'Je suis disponible pour un projet en Python.',
    'Le réseau est lent aujourd''hui, je réessaie plus tard.',
    'Bonne idée, on peut en parler pendant la pause.', 'Je viens de finir mon projet de fin de formation.',
    'Qui a des conseils pour rédiger un CV ?', 'Merci, à demain !',
    'Une entreprise de Bobo cherche un technicien réseau.', 'J''ai mis à jour mon profil.',
    'Le mentor a validé notre maquette Figma.', 'C''est noté, merci pour l''information.',
    'Quelqu''un pour réviser SQL ensemble ?', 'Bon courage pour les entretiens !'
]) AS texte;
CREATE UNIQUE INDEX ON phrases (num);

INSERT INTO message (conversation_id, expediteur_id, contenu, date_envoi, epingle, supprime_le, supprime_par_id)
SELECT c.id,
       CASE WHEN m % 100 = 0 THEN (SELECT id FROM a WHERE a.num = 1 + (m / 100) % 5)
            ELSE (SELECT id FROM p WHERE p.num = 200 * ((m * 7) % 250) + fn.num) END,
       (SELECT texte FROM phrases WHERE phrases.num = 1 + (m * 7 + fn.num) % 30),
       r.maintenant - interval '30 days' + m * interval '43 minutes',
       m = 1,
       CASE WHEN m % 500 = 250 THEN r.maintenant - interval '1 day' END,
       CASE WHEN m % 500 = 250 THEN (SELECT id FROM a WHERE a.num = 1) END
FROM conversation c
JOIN f fn ON fn.id = c.formation_id
CROSS JOIN generate_series(1, 1000) m
CROSS JOIN reglages r
WHERE c.type = 'GROUPE'
ORDER BY c.id, m;

INSERT INTO message (conversation_id, expediteur_id, contenu, date_envoi)
SELECT c.id,
       CASE WHEN m % 2 = 1 THEN c.utilisateur_a_id ELSE c.utilisateur_b_id END,
       (SELECT texte FROM phrases WHERE phrases.num = 1 + (m * 11 + c.id) % 30),
       r.maintenant - ((1 + c.id % 28) || ' days')::interval + m * interval '5 minutes'
FROM conversation c
CROSS JOIN generate_series(1, 15) m
CROSS JOIN reglages r
WHERE c.type = 'PRIVEE'
ORDER BY c.id, m;

-- 11. Lectures : qui a lu jusqu'où (une partie des messages reste non lue) -----------------
CREATE TEMP TABLE dernier AS
SELECT conversation_id, max(id) AS dernier_id FROM message GROUP BY conversation_id;
CREATE UNIQUE INDEX ON dernier (conversation_id);

-- Conversations privées : A a tout lu ; B a 2 messages non lus dans une conversation sur 3
INSERT INTO lecture_conversation (conversation_id, utilisateur_id, dernier_message_lu_id, date_lecture)
SELECT c.id, c.utilisateur_a_id, d.dernier_id, r.maintenant - interval '1 hour'
FROM conversation c JOIN dernier d ON d.conversation_id = c.id CROSS JOIN reglages r
WHERE c.type = 'PRIVEE'
UNION ALL
SELECT c.id, c.utilisateur_b_id, d.dernier_id - CASE WHEN c.id % 3 = 0 THEN 2 ELSE 0 END,
       r.maintenant - interval '2 hours'
FROM conversation c JOIN dernier d ON d.conversation_id = c.id CROSS JOIN reglages r
WHERE c.type = 'PRIVEE';

-- Groupes : chaque participant a lu le groupe de sa 1re formation (0 à 14 messages de retard),
-- chaque administrateur a lu tous les groupes
INSERT INTO lecture_conversation (conversation_id, utilisateur_id, dernier_message_lu_id, date_lecture)
SELECT c.id, p.id, d.dernier_id - p.num % 15, r.maintenant - interval '1 day'
FROM p
JOIN f ON f.num = ((p.num - 1) % 200) + 1
JOIN conversation c ON c.formation_id = f.id
JOIN dernier d ON d.conversation_id = c.id
CROSS JOIN reglages r
UNION ALL
SELECT c.id, a.id, d.dernier_id, r.maintenant - interval '1 day'
FROM a
CROSS JOIN conversation c
JOIN dernier d ON d.conversation_id = c.id
CROSS JOIN reglages r
WHERE c.type = 'GROUPE';

-- 12. Notifications de la messagerie ---------------------------------------------------------
INSERT INTO notification (participant_id, type, date_envoi, lue, utilisateur_lie_id, conversation_id)
SELECT c.utilisateur_b_id, 'NOUVEAU_MESSAGE', r.maintenant - interval '30 minutes', FALSE,
       c.utilisateur_a_id, c.id
FROM conversation c CROSS JOIN reglages r
WHERE c.type = 'PRIVEE' AND c.id % 3 = 0;

INSERT INTO notification (participant_id, type, date_envoi, lue, utilisateur_lie_id)
SELECT dc.destinataire_id, 'DEMANDE_CONTACT', dc.date_demande, dc.statut <> 'EN_ATTENTE', dc.demandeur_id
FROM demande_contact dc
UNION ALL
SELECT dc.demandeur_id, 'DEMANDE_ACCEPTEE', dc.date_reponse, TRUE, dc.destinataire_id
FROM demande_contact dc WHERE dc.statut = 'ACCEPTEE';

-- 13. Partages de position : 2 000 actifs autour de Ouagadougou ---------------------------
INSERT INTO partage_position (utilisateur_id, visibilite, latitude, longitude, precision_metres,
                              date_position, date_debut, date_fin)
SELECT p.id,
       CASE WHEN p.num % 10 < 3 THEN 'TOUS' WHEN p.num % 10 < 8 THEN 'CONTACTS' ELSE 'CHOISIS' END,
       12.3714 + ((p.num * 37) % 2000 - 1000) / 10000.0,
       -1.5197 + ((p.num * 53) % 2000 - 1000) / 10000.0,
       10 + p.num % 90,
       r.maintenant - ((p.num % 10) || ' minutes')::interval,
       r.maintenant - interval '30 minutes',
       CASE WHEN p.num % 3 = 0 THEN NULL
            WHEN p.num % 2 = 0 THEN r.maintenant + interval '8 hours'
            ELSE r.maintenant + interval '1 hour' END
FROM p CROSS JOIN reglages r
WHERE p.num <= 2000;

INSERT INTO partage_position_destinataire (utilisateur_id, destinataire_id)
SELECT p.id, q.id
FROM p
JOIN generate_series(1, 2) k ON TRUE
JOIN p q ON q.num = p.num + 200 * k
WHERE p.num <= 2000 AND p.num % 10 >= 8;

-- 14. Signalements : 60 sur des membres, 40 sur des messages de groupe ----------------------
INSERT INTO signalement (auteur_id, membre_id, motif, statut, date_signalement, traite_par_id, date_traitement)
SELECT x.id, y.id, 'Profil suspect (signalement de test)',
       CASE WHEN i % 2 = 0 THEN 'TRAITE' ELSE 'OUVERT' END,
       r.maintenant - ((i % 20) || ' days')::interval,
       CASE WHEN i % 2 = 0 THEN (SELECT id FROM a WHERE a.num = 1) END,
       CASE WHEN i % 2 = 0 THEN r.maintenant - interval '1 day' END
FROM generate_series(1, 60) i
JOIN p x ON x.num = 40000 + i
JOIN p y ON y.num = 41000 + i
CROSS JOIN reglages r;

INSERT INTO signalement (auteur_id, message_id, motif, statut, date_signalement)
SELECT au.id, premier.id, 'Message hors sujet (signalement de test)', 'OUVERT',
       r.maintenant - interval '2 days'
FROM (SELECT DISTINCT ON (c.formation_id) c.formation_id, msg.id, msg.expediteur_id
      FROM message msg JOIN conversation c ON c.id = msg.conversation_id
      WHERE c.type = 'GROUPE'
      ORDER BY c.formation_id, msg.id) premier
JOIN f ON f.id = premier.formation_id
JOIN p au ON au.num = 200 * 249 + f.num
CROSS JOIN reglages r
WHERE f.num <= 40 AND au.id <> premier.expediteur_id;

COMMIT;

-- 15. Statistiques à jour pour le planificateur de requêtes, puis bilan ---------------------
ANALYZE;

SELECT tableau.nom AS "table", tableau.lignes AS "lignes"
FROM (
    SELECT 'formation' AS nom, (SELECT count(*) FROM formation) AS lignes, 1 AS ordre
    UNION ALL SELECT 'utilisateur', (SELECT count(*) FROM utilisateur), 2
    UNION ALL SELECT 'parcours', (SELECT count(*) FROM parcours), 3
    UNION ALL SELECT 'periode_parcours', (SELECT count(*) FROM periode_parcours), 4
    UNION ALL SELECT 'offre', (SELECT count(*) FROM offre), 5
    UNION ALL SELECT 'offre_formation', (SELECT count(*) FROM offre_formation), 6
    UNION ALL SELECT 'favori', (SELECT count(*) FROM favori), 7
    UNION ALL SELECT 'candidature', (SELECT count(*) FROM candidature), 8
    UNION ALL SELECT 'notification', (SELECT count(*) FROM notification), 9
    UNION ALL SELECT 'demande_contact', (SELECT count(*) FROM demande_contact), 10
    UNION ALL SELECT 'conversation', (SELECT count(*) FROM conversation), 11
    UNION ALL SELECT 'message', (SELECT count(*) FROM message), 12
    UNION ALL SELECT 'lecture_conversation', (SELECT count(*) FROM lecture_conversation), 13
    UNION ALL SELECT 'partage_position', (SELECT count(*) FROM partage_position), 14
    UNION ALL SELECT 'partage_position_destinataire', (SELECT count(*) FROM partage_position_destinataire), 15
    UNION ALL SELECT 'signalement', (SELECT count(*) FROM signalement), 16
    UNION ALL SELECT 'jeton', (SELECT count(*) FROM jeton), 17
) tableau
ORDER BY tableau.ordre;
