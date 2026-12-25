-- V6 : index de performance (test de charge, issue #34).
-- Uniquement des CREATE INDEX : aucune table, colonne ni contrainte n'est modifiée.
-- Gains mesurés avec EXPLAIN (ANALYZE, BUFFERS) sur la base de test odc_charge
-- (50 000 participants, 200 formations, 500 000 messages ; voir charge/donnees/remplir.sql).

-- Recherche du compte connecté par son e-mail, sans tenir compte des majuscules :
-- UtilisateurDepot.findByEmailIgnoreCase / existsByEmailIgnoreCase (lower(email) = lower(:email)),
-- appelée à chaque requête par ServiceUtilisateurConnecte, et la mise à jour
-- UtilisateurDepot.enregistrerActivite (statut « en ligne »).
-- Gain : recherche 21,5 ms -> 0,23 ms ; mise à jour de l'activité 19,2 ms -> 0,8 ms
-- (parcours complet des 50 000 comptes remplacé par une lecture d'index).
CREATE INDEX idx_utilisateur_email_minuscules ON utilisateur (lower(email));

-- Annuaire, filtre « début du nom ou du prénom » (MembreDepot.chercher :
-- lower(u.nom) LIKE 'ou%' OR lower(u.prenom) LIKE 'ou%'). text_pattern_ops permet à
-- PostgreSQL d'utiliser l'index pour un LIKE « commence par », quelle que soit la collation.
-- Gain : comptage des résultats 25,5 ms -> 9,7 ms (les deux index sont combinés).
CREATE INDEX idx_utilisateur_nom_prefixe ON utilisateur (lower(nom) text_pattern_ops);
CREATE INDEX idx_utilisateur_prenom_prefixe ON utilisateur (lower(prenom) text_pattern_ops);

-- Annuaire trié par nom puis prénom (MembreDepot.chercher : comptes ACTIF,
-- ORDER BY lower(u.nom), lower(u.prenom), u.id) : la première page se lit dans l'index
-- au lieu de trier les 50 000 comptes.
-- Gain : page sans filtre 55,4 ms -> 0,05 ms ; page filtrée par nom 62,3 ms -> 1,8 ms.
CREATE INDEX idx_utilisateur_annuaire_tri ON utilisateur (lower(nom), lower(prenom), id)
    WHERE statut = 'ACTIF';

-- Nombre d'administrateurs actifs et en ligne, ajouté au nombre de membres de chaque groupe
-- (RegleMembres.MEMBRES_DES_FORMATIONS, liste des conversations et messages d'un groupe).
-- Gain : 44,4 ms -> 0,18 ms (5 lignes lues au lieu de 50 005).
CREATE INDEX idx_utilisateur_admins_actifs ON utilisateur (derniere_activite)
    WHERE role = 'ADMIN' AND statut = 'ACTIF';
