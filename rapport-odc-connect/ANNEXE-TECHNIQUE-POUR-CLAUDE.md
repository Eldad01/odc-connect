# Annexe technique — pour Claude

**À lire après validation du rapport principal `RAPPORT-ODC-CONNECT.md`.**  
Cette annexe donne les repères précis pour implémenter la cible sans repartir de zéro. Elle respecte les règles de `AGENTS.md` : code et messages en français (identifiants sans accents), API en français au pluriel, contrôleurs sans logique, DTO en `record` validés, pagination 20/100, exceptions du paquet `exception`, tests JUnit 5/Mockito/Testcontainers, une tâche = une pull request.

> **Règles strictes à ne pas oublier :**
> - Ne jamais modifier un script Flyway existant (`V1__...`, `V2__...`). **Ne pas créer soi-même de nouveau script** : décrire les changements de base dans la description de PR ; Eldad les rédige.
> - Ne pas modifier `compose.yaml`, `pom.xml`, `application.properties`, `.env.example`, `.github/` ni le code des autres membres, sauf ajouts autorisés mot pour mot par la fiche du membre. Toute nouvelle dépendance doit être validée par Eldad / le chef de projet.
> - Ne jamais lire, afficher ni envoyer `.env`. Aucun secret, mot de passe, jeton ni donnée personnelle dans les journaux.
> - Travailler sur sa branche, jamais sur `develop`/`main`. `.\mvnw verify` doit réussir avant chaque PR.

---

## 1. État du dépôt et périmètre de départ

### 1.1 Ce qui existe dans le dépôt

- Backend Spring Boot 4.1.2 / Java 25 / Maven (`backend/`), PostgreSQL 18, Flyway, Spring Data JPA, validation, Actuator, springdoc OpenAPI, e-mail (Spring Mail + Thymeleaf), tests JUnit 5/Mockito/Testcontainers.
- Frontend Angular 22 + Tailwind (`frontend/`), routes provisoires participant/admin, pages offres, favoris, notifications, profil, administration.
- Migrations : `V1__creation_tables.sql`, `V2__parcours_periodes_candidatures.sql`.
- Fiches et conventions : `AGENTS.md`, `docs/agents/{barry,isabelle,jean-jacques,pare}.md`, `docs/deploiement.md`, `docs/sauvegarde.md`.

### 1.2 Ce qui est prévu ou en cours sur les branches

| Partie | État / fiche | Impact pour la cible |
|---|---|---|
| Sécurité, auth, mot de passe | Fiche Isabelle (Spring Security JWT, BCrypt, jetons, blocage) | À fusionner ; base des droits `ADMIN`, `PARTICIPANT` + nouveau `MODERATEUR`. |
| Participants, comptes, import, parcours | Branche `Jean-Jacques` (tâches 1 à 4 faites ; tâche 5 non faite ; tâche 6 en attente) | Garder comptes/import/`GET /moi/parcours` ; retirer déclaration/attestation et vérification. |
| Offres, favoris, notifications, candidatures | Socle V1/V2 ; fiche Barry pour les offres ; fiche Paré pour notifications/e-mails/favoris/candidatures | Adapter les offres (PDF, « Clôturée », plus de candidature directe) ; étendre les notifications. |
| Frontend | Routes et coquilles provisoires | Ajouter navigation communauté ; masquer `profil/declarer`, `admin/verifications`, `candidatures` ; ajouter badges Bientôt/Bêta. |
| Déploiement / sauvegarde | Docker Compose, Nginx HTTPS, scripts sauvegarde/restauration | Ajouter volume de stockage des médias, sauvegarde des fichiers, supervision. |

### 1.3 Hors périmètre à ne pas implémenter

- Déclaration de formation par le participant, dépôt d'attestation, vérification admin (`POST/PUT/DELETE /moi/parcours`, `/moi/periodes/**`, `/periodes/**` vérification). Conserver `GET /moi/parcours` pour l'affichage du profil. Ne pas supprimer les tables `parcours`, `periode_parcours`, `attestation` sans décision d'Eldad.
- Candidature directe et suivi de candidatures (`POST/DELETE /moi/candidatures`, écran `candidatures`). Les tables `candidature` restent dormantes.
- Gamification (points, niveaux, classement, activité), questions d'adhésion, AutoDM, découverte publique, paiements/abonnement/affiliation, hébergement de live vidéo, blocage entre membres, application mobile native, cours complets/quiz/certificats.
- Follow / Followers (abonnement entre membres) et nom d'utilisateur public (@handle) : pas de colonne `username`, l'e-mail reste unique pour la connexion ; affichage `nom` + `prenom` sans contrainte d'unicité.
- Barre de recherche globale ou par groupe en v1 : pas d'endpoint ni de moteur de recherche dédié ; uniquement des filtres simples (listes paginées).
- Import en masse : code existant conservé, interface et tests de charge reportés en phase 3.
- Recrutement automatique : phase 3, derrière un drapeau ou visible « Bientôt ».

---

## 2. Architecture cible recommandée

- **Monolithe modulaire Spring Boot** : un seul déploiement, un seul schéma PostgreSQL, packages par domaine dans `com.odc.backend` :
  `compte`, `groupe`, `publication`, `ressource`, `calendrier`, `signalement`, `offre`, `notification`, `messagerie`, `fichier`, `securite`, `configuration`, `exception`, `planificateur`.
  Adapter aux conventions existantes (`entite`, `depot`, `service`, `controleur`, `dto`, `convertisseur`).
- **Pas de microservices** : un seul processus, traitements asynchrones via `@Async`/`@Scheduled` et événements Spring. Si plusieurs instances plus tard : verrouillage des tâches (`ShedLock` PostgreSQL) et éventuellement Redis pour rate limiting/broker WebSocket.
- **Stockage de fichiers** derrière une interface `ServiceStockageFichiers` :
  - implémentation `StockageLocal` (volume persistant Docker hors dossier public) pour la v1 ;
  - implémentation `StockageS3` (MinIO/OVH/Scaleway) plus tard sans changer les services ;
  - clé de stockage aléatoire (UUID), jamais le nom d'origine ; métadonnées dans la table `fichier`.
- **Frontend Angular 22** : standalone components, signals, lazy loading, Tailwind ; site mobile-first ; PWA optionnelle ; pas de bibliothèque UI lourde supplémentaire (Angular CDK si besoin).
- **Sécurité** : Spring Security JWT + contrôle d'accès au niveau service pour les ressources liées aux groupes (`VerifierAccesGroupe`), en plus de `@PreAuthorize` sur les contrôleurs.

---

## 3. Modèle de données proposé (spécification pour Eldad, pas un script à créer)

> Les noms ci-dessous sont des propositions en français sans accents. Les contraintes `CHECK` et index sont à adapter au style PostgreSQL du projet. Toute migration est rédigée par Eldad dans une nouvelle version (V3 ou plusieurs scripts).

### 3.1 Évolution de `utilisateur`

Ajouts :

- `telephone_chiffre` (texte, chiffré AES-GCM côté application) ;
- `empreinte_telephone` (varchar 64, UNIQUE, HMAC-SHA256 du numéro normalisé E.164) — permet l'unicité sans stocker le numéro en clair ;
- `bio` varchar(500) NULL (profil public, texte libre nettoyé côté service) ;
- `avatar_fichier_id` BIGINT NULL REFERENCES `fichier`(id) (photo de profil ; image contrôlée/redimensionnée comme les autres uploads) ;
- `derniere_activite_le` timestamp NULL (statut « en ligne » : actif dans les 5 dernières minutes ; mis à jour au plus toutes les 2 minutes, index sur cette colonne) ;
- `suspendu_volontairement` boolean NOT NULL DEFAULT FALSE ;
- `suppression_demandee_le` timestamp NULL ;
- `anonymise_le` timestamp NULL ;
- **Pas de colonne `username` ni de contrainte UNIQUE sur `nom`/`prenom`** : l'unicité de connexion reste `email` (et `empreinte_telephone` pour les participants).
- `role` : ajouter la valeur `MODERATEUR` au `CHECK` (ADMIN, PARTICIPANT, MODERATEUR).
- `CHECK (role <> 'PARTICIPANT' OR empreinte_telephone IS NOT NULL)` : le téléphone est obligatoire pour les participants, mais pas pour les admins/moderateurs.
- `mot_de_passe` : un compte supprimé/anonymisé doit avoir un mot de passe inutilisable (valeur aléatoire hachée) et un e-mail remplacé (ex. `supprime-{id}@invalide.local`), avec `statut = SUSPENDU_INACTIF`.

Statuts existants conservés : `INVITATION_ENVOYEE`, `ACTIF`, `SUSPENDU_INACTIF`. Seul `ACTIF` se connecte (sauf endpoint de réactivation volontaire à définir si retenu).

### 3.2 Nouvelles tables principales

1. **`lien_inscription`**
   - `id`, `jeton_hache` varchar(64) UNIQUE, `formation_id` FK formation, `statut_formation` (`EN_COURS`, `TERMINEE`, `ABANDONNEE`), `type` (`INDIVIDUEL`, `CAMPAGNE`, `RECRUTEMENT`), `email_invite` nullable, `date_expiration`, `max_utilisations` int nullable, `utilisations` int DEFAULT 0, `actif` boolean, `cree_par` FK utilisateur, `date_creation`.
   - Seul le hachage SHA-256 du jeton est stocké. Le lien frontend : `<app.frontend.url>/inscription?token=...`.
   - `RECRUTEMENT` est prévu pour la phase 3 (validation automatique + ajout au groupe) ; ne pas l'exposer en v1.

2. **`groupe`**
   - `id`, `formation_id` FK formation UNIQUE nullable, `nom` varchar(150) UNIQUE, `description` text, `image_couverture_id` FK fichier nullable, `image_presentation_id` FK fichier nullable, `video_presentation_url` varchar(1000) nullable, `actif` boolean DEFAULT TRUE, `cree_par` FK utilisateur, `date_creation`, `date_modification`.
   - Un groupe lié à une formation = espace de cette formation. Un groupe sans formation = espace général/annonces (optionnel).
   - Page À propos : `description` + image de couverture + **image de présentation ou vidéo par lien externe** (les deux peuvent être NULL ; contrôle service : URL `http(s)` uniquement, formats vidéo externes autorisés).
   - Table **`galerie_groupe`** : `id`, `groupe_id` FK groupe ON DELETE CASCADE, `fichier_id` FK fichier, `legende` varchar(200) nullable, `ordre` int, `date_creation`. Limite conseillée : 6 images par groupe (5 Mo max chacune, formats image autorisés). Index (`groupe_id`, `ordre`).

3. **`regle_groupe`**
   - `id`, `groupe_id` FK groupe ON DELETE CASCADE, `texte` varchar(1000), `ordre` int, `date_creation`, `date_modification`.

4. **`membre_groupe`**
   - `id`, `groupe_id`, `utilisateur_id`, `role_groupe` (`MEMBRE`, `MODERATEUR`), `actif` boolean, `date_adhesion`, `date_fin` nullable (pour modérateur temporaire).
   - UNIQUE (`groupe_id`, `utilisateur_id`). Index sur `utilisateur_id`.
   - Un participant accepté dans une formation est ajouté ici (`MEMBRE`) et obtient un `parcours` + `periode_parcours` VALIDE (voir 3.3). Un modérateur est ajouté ici (`MODERATEUR`) + `affectation_moderateur`.

5. **`demande_adhesion`**
   - `id`, `utilisateur_id`, `groupe_id`, `statut` (`EN_ATTENTE`, `ACCEPTEE`, `REFUSEE`, `ANNULEE`), `motif` varchar(500) nullable, `traite_par` nullable, `date_traitement` nullable, `date_creation`.
   - Index unique partiel : une seule demande `EN_ATTENTE` par (`utilisateur_id`, `groupe_id`).

6. **`categorie`**
   - `id`, `nom` varchar(100) UNIQUE, `description` varchar(500), `couleur` varchar(7), `ordre` int, `permission` (`TOUS`, `ADMIN_MODERATEUR`, `ADMIN`), `actif` boolean DEFAULT TRUE.
   - Catégories communes à la plateforme (comme Skool dans une communauté). `ADMIN_MODERATEUR` = publication réservée admin/modérateur ; `ADMIN` = admin seulement.

7. **`fichier`**
   - `id`, `cle_stockage` varchar(255) UNIQUE, `nom_origine` varchar(255), `type_mime` varchar(100), `taille` bigint, `checksum_sha256` varchar(64), `largeur` int nullable, `hauteur` int nullable, `duree_secondes` int nullable, `cree_par` FK utilisateur, `date_creation`.
   - Contraintes de taille et de type vérifiées côté service + base (taille > 0 et <= limite).

8. **`publication`**
   - `id`, `groupe_id` FK groupe nullable (NULL = annonce globale réservée à l'ADMIN), `auteur_id` FK utilisateur, `categorie_id` FK categorie nullable, `titre` varchar(200) NOT NULL, `contenu` text, `type` (`TEXTE`, `IMAGE`, `VIDEO`, `FICHIER`, `LIEN`, `SONDAGE`), `lien_url` varchar(1000) nullable, `epingle` boolean DEFAULT FALSE, `epingle_par` nullable, `epinglee_le` nullable, `statut` (`PUBLIEE`, `MASQUEE`, `SUPPRIMEE`), `date_creation`, `date_modification`.
   - Table de liaison **`publication_fichier`** (`publication_id`, `fichier_id`, `ordre`) pour permettre plusieurs médias plus tard ; en v1 limiter à un média/fichier (ou 4 images max si décidé).
   - Validation : `groupe_id NULL` réservé ADMIN ; sinon auteur membre actif du groupe ou modérateur actif du groupe ; catégorie active et permission compatible avec le rôle ; cohérence type/lien/fichier ; `titre` obligatoire (2 à 200 caractères) et `type = SONDAGE` exige un sondage lié (voir 20).
   - Index : (`groupe_id`, `statut`, `epingle` DESC, `date_creation` DESC) ; (`date_creation` DESC) pour le fil global ; (`auteur_id`).

9. **`commentaire`**
   - `id`, `publication_id`, `auteur_id`, `contenu` varchar(2000), `statut` (`PUBLIE`, `MASQUE`, `SUPPRIME`), `date_creation`, `date_modification`.
   - Index (`publication_id`, `date_creation`).

10. **`reaction_publication`** (like)
    - `publication_id`, `utilisateur_id`, `date_creation` ; PRIMARY KEY (`publication_id`, `utilisateur_id`). Un like par membre et par publication.

11. **`signalement`**
    - `id`, `signale_par_id`, `cible_type` (`PUBLICATION`, `COMMENTAIRE`, `MEMBRE`, `MESSAGE`), `cible_id`, `motif` (`CONTENU_INAPPROPRIE`, `HARCELEMENT`, `SPAM`, `FAUSSE_INFORMATION`, `AUTRE`), `description` varchar(1000), `statut` (`NOUVEAU`, `EN_COURS`, `TRAITE`, `REJETE`), `traite_par_id` nullable, `date_traitement` nullable, `decision` varchar(500) nullable, `date_creation`.
    - Index (`statut`, `date_creation`), (`cible_type`, `cible_id`). Éviter les doublons ouverts d'un même membre sur la même cible.

12. **`module_formation`**
    - `id`, `groupe_id` FK groupe, `titre` varchar(150), `description` text, `ordre` int, `actif` boolean.
    - Exemple : groupe « Full Stack » → modules Frontend, Backend, Softskills.

13. **`ressource`**
    - `id`, `module_id` FK module_formation, `titre` varchar(200), `description` text, `type` (`DOCUMENT`, `LIEN`), `fichier_id` FK fichier nullable, `lien_url` varchar(1000) nullable, `ordre` int, `visible` boolean DEFAULT TRUE, `cree_par` FK utilisateur, `date_creation`, `date_modification`.
    - `CHECK` de cohérence : DOCUMENT ⇒ `fichier_id` non nul ; LIEN ⇒ `lien_url` non nul.

14. **`affectation_moderateur`**
    - `id`, `utilisateur_id` (rôle MODERATEUR), `groupe_id`, `module_id` FK module_formation nullable, `date_debut`, `date_fin` nullable.
    - Permet un accès limité à un groupe et/ou un module, temporaire. Index (`utilisateur_id`, `groupe_id`).

15. **`evenement`**
    - `id`, `groupe_id` FK groupe nullable (global admin), `module_id` FK module_formation nullable, `titre` varchar(200), `description` text, `type` (`SESSION_PRESENTIEL`, `SESSION_EN_LIGNE`, `DEVOIR`, `AUTRE`), `debut` timestamp, `fin` timestamp nullable, `lieu` varchar(500) nullable, `lien_externe` varchar(1000) nullable, `annule` boolean DEFAULT FALSE, `cree_par`, `date_creation`, `date_modification`.
    - `CHECK (fin IS NULL OR fin >= debut)`. `SESSION_EN_LIGNE` ⇒ `lien_externe` obligatoire ; `SESSION_PRESENTIEL` ⇒ `lieu` obligatoire (contrôle service + check).
    - Index (`groupe_id`, `debut`), (`debut`).

16. **`message_prive`**
    - `id`, `expediteur_id`, `destinataire_id`, `contenu` varchar(2000), `date_envoi`, `lu_le` nullable, `masque_expediteur` boolean DEFAULT FALSE, `masque_destinataire` boolean DEFAULT FALSE.
    - `CHECK (expediteur_id <> destinataire_id)`. Index (`expediteur_id`, `destinataire_id`, `date_envoi`), (`destinataire_id`, `lu_le`).
    - Pas de blocage. Signalement possible via `signalement` cible `MESSAGE`.

17. **`notification_utilisateur`** (recommandé pour remplacer progressivement la table `notification` centrée sur les offres)
    - `id`, `utilisateur_id`, `type` (`NOUVELLE_OFFRE`, `RAPPEL_OFFRE`, `NOUVELLE_PUBLICATION`, `NOUVEL_EVENEMENT`, `MODIFICATION_EVENEMENT`, `RAPPEL_EVENEMENT`, `NOUVEAU_MESSAGE`, `ANNONCE_ADMIN`, `DEMANDE_ADHESION`, `SIGNALEMENT`), `titre` varchar(200), `message` varchar(500), `lien` varchar(500), `cible_type` (`OFFRE`, `PUBLICATION`, `EVENEMENT`, `MESSAGE`, `DEMANDE`, `SIGNALEMENT`, `AUCUNE`), `cible_id` nullable, `lue` boolean DEFAULT FALSE, `date_creation`, `date_lecture` nullable.
    - Index (`utilisateur_id`, `lue`, `date_creation` DESC).
    - Unicité fonctionnelle : pas de doublon pour un même utilisateur, un même type et une même cible (contrainte ou contrôle service ; attention aux `NULL`).
    - Alternative minimale si Eldad préfère : conserver `notification` pour les offres et créer `notification_utilisateur` pour le reste ; l'interface devra alors fusionner les deux sources. La migration des lignes existantes est plus propre.

18. **`parametres_notification`** (existant)
    - Ajouter `notifications_publications` boolean DEFAULT FALSE, `notifications_evenements` boolean DEFAULT TRUE, `notifications_messages` boolean DEFAULT TRUE.
    - Conserver `notifications_actives` (offres) et `rappels_actifs` (rappels d'offres/événements).

19. **`journal_audit`**
    - `id`, `acteur_id` nullable, `action` varchar(100), `cible_type` varchar(50), `cible_id` nullable, `details` jsonb nullable, `date_creation`.
    - Actions à tracer : changement de statut, suspension/réactivation, suppression/anonymisation, acceptation/refus de demande, création/révocation de lien, modification de rôle, masquage de contenu, traitement de signalement, création/suppression de groupe/catégorie, modification d'événement, modification de la page À propos/galerie, création/suppression de sondage/checklist. Aucune donnée personnelle sensible dans `details`.

20. **`sondage`**, **`sondage_option`**, **`sondage_vote`** (sondage dans une publication)
    - `sondage` : `id`, `publication_id` FK publication UNIQUE ON DELETE CASCADE, `question` varchar(300) NOT NULL, `date_cloture` timestamp NULL, `date_creation`.
    - `sondage_option` : `id`, `sondage_id` FK sondage ON DELETE CASCADE, `libelle` varchar(200) NOT NULL, `ordre` int NOT NULL ; **2 à 5 options** obligatoires (contrôle service), non modifiables après le premier vote (seule la clôture ou la suppression de la publication est possible).
    - `sondage_vote` : `id`, `sondage_id` FK sondage ON DELETE CASCADE, `option_id` FK sondage_option, `utilisateur_id` FK utilisateur, `date_creation` ; **UNIQUE (`sondage_id`, `utilisateur_id`)** = un vote par membre. Contrôle service : l'option appartient au sondage ; votant membre actif du groupe (ou modérateur affecté) ; vote refusé si `date_cloture` dépassée ou publication masquée/supprimée.
    - Résultats : décompte par option renvoyé dans le DTO. Un participant ne voit les décomptes **qu'après avoir voté** (ou si c'est son propre sondage) ; admin/modérateur du groupe voient toujours tout. Aucun champ de classement/points.

21. **`element_accueil`** et **`progression_accueil`** (checklist « Welcome! Start here »)
    - `element_accueil` : `id`, `groupe_id` FK groupe nullable (NULL = checklist globale), `titre` varchar(200) NOT NULL, `description` varchar(500) NULL, `type_validation` (`MANUEL`, `PROFIL_COMPLET`, `PREMIER_POST`, `PREMIER_COMMENTAIRE`, `AGENDA_CONSULTE`), `ordre` int, `actif` boolean DEFAULT TRUE, `date_creation`, `date_modification`.
    - `progression_accueil` : `utilisateur_id` FK utilisateur, `element_id` FK element_accueil ON DELETE CASCADE, `date_completion` timestamp NOT NULL, **PRIMARY KEY (`utilisateur_id`, `element_id`)**.
    - Contrôle service : cocher manuellement uniquement les éléments `MANUEL` ; les autres sont validés automatiquement par les événements correspondants (profil complété, premier post/commentaire, consultation du calendrier) ; progression limitée aux groupes de l'utilisateur ; pas de points ni de classement. Jeu de tâches par défaut recommandé : compléter son profil, lire les règles, publier ou commenter, consulter le calendrier.

22. **Présence en ligne (pas de nouvelle table)**
    - Utiliser `utilisateur.derniere_activite_le` (index) : est « en ligne » un membre dont la dernière activité date de moins de 5 minutes (valeur réglable).
    - Mise à jour au plus toutes les 2 minutes dans un filtre/intercepteur sur requête authentifiée ou heartbeat WebSocket, pour éviter une écriture à chaque requête.
    - Le compteur en ligne et le filtre « En ligne » ne renvoient jamais l'horodatage exact aux autres membres ; l'admin peut voir l'activité récente sans données sensibles.

### 3.3 Réutilisation de `parcours` / `periode_parcours` / `offre`

- **Parcours** : quand un participant est ajouté à une formation (lien d'inscription ou demande acceptée), créer un `parcours` (`participant_id`, `formation_id`) s'il n'existe pas, et une `periode_parcours` avec `statut` choisi par l'admin (ou `EN_COURS` par défaut pour une demande), `verification = VALIDE` (car c'est l'ODC qui inscrit), dates facultatives. La contrainte unique (`participant_id`, `formation_id`) empêche les doublons.
- **Offre** : ajouter `fichier_id` FK `fichier` nullable (PDF d'offre ou formulaire de candidature) ; `contact_candidature` reste le lien ou l'e-mail externe. Supprimer/masquer les endpoints de candidature ; la table `candidature` reste dormante. Le statut `CLOTUREE`/`EXPIREE` existant doit s'afficher « Clôturée »/« Expirée » côté API/frontend ; ne pas exposer de libellé anglais.
- **Notifications d'offres** : conserver l'événement `OffrePublieeEvenement(offreId)` et les règles RG 07/08/14 ; brancher `EcouteurNotifications` sur la nouvelle table générique ou sur l'ancienne selon la décision d'Eldad.

---

## 4. Permissions (matrice de contrôle)

| Action | ADMIN | PARTICIPANT | MODERATEUR (scopé) |
|---|---|---|---|
| Gérer les comptes, statuts, invitations | Oui | Non | Non |
| Voir les numéros de téléphone | Oui (masqué ou via outil admin) | Non | Non |
| Créer/modifier groupe, catégories, règles | Oui | Non | Non |
| Publier une annonce globale (`groupe_id NULL`) | Oui | Non | Non |
| Publier/commenter dans un groupe | Oui | Oui, si membre actif | Oui, si affectation active |
| Liker une publication | Oui | Oui, si membre actif | Oui, si affectation active |
| Épingler une publication | Oui | Non | Oui dans son groupe |
| Créer une catégorie réservée | Oui | Non | Non |
| Publier dans une catégorie `ADMIN` | Oui | Non | Non |
| Publier dans une catégorie `ADMIN_MODERATEUR` | Oui | Non | Oui |
| Demander à rejoindre un groupe | Non (il crée/ajoute) | Oui | Non |
| Accepter/refuser une demande | Oui | Non | Non |
| Voir l'annuaire (filtres Membres / Modérateurs / Administrateurs / En ligne, sans contact) | Oui | Oui | Oui (et figurer dans le filtre Modérateurs) |
| Voir un profil public (avatar, bio, formations, en ligne, contributions dans groupes communs, sans e-mail/téléphone) | Oui | Oui | Oui |
| Modifier son propre profil (avatar, bio, nom/prénom, téléphone, mot de passe) | Oui | Oui | Oui |
| Voir les membres d'un groupe et le compteur de membres/en ligne | Oui | Oui, si membre | Oui, si affecté |
| Gérer la page À propos d'un groupe (description, image/vidéo, galerie) | Oui | Non | Non |
| Créer et voter à un sondage dans une publication | Oui | Oui, si membre actif | Oui, si affectation active |
| Configurer la checklist d'accueil | Oui | Non | Non |
| Cocher sa progression de checklist d'accueil | Oui | Oui | Oui |
| Gérer les ressources d'un module | Oui | Non | Oui, si module affecté |
| Créer/modifier événement | Oui | Non | Oui, dans son groupe/module |
| Publier/modifier/supprimer une offre | Oui | Non | Non |
| Télécharger le PDF d'une offre | Oui | Oui (connecté) | Oui (connecté) |
| Signaler publication/commentaire/membre/message | Oui | Oui | Oui |
| Traiter les signalements | Oui (tous) | Non | Oui (contenus de son groupe/module uniquement ; pas les membres ni messages privés) |
| Chat privé 1 à 1 | Oui (en tant qu'utilisateur) | Oui | Oui (bêta) |
| Suspendre/supprimer son propre compte | Oui | Oui | Oui |
| Voir les statistiques | Oui | Non | Non |

**Règle d'or :** chaque endpoint qui reçoit un `groupeId`, `publicationId`, `ressourceId`, `evenementId` ou `moduleId` vérifie côté service que l'utilisateur connecté a le droit d'agir sur **cet objet précis**, pas seulement qu'il a le bon rôle général. Tester les accès croisés (participant d'un autre groupe, modérateur d'un autre module).

---

## 5. Endpoints API proposés

> Les chemins respectent le style existant. Les endpoints existants non listés comme « à retirer » restent en place. Les statuts HTTP suivent `GestionnaireErreurs` (400, 401, 403, 404, 409, 410).

### 5.1 Authentification et inscription

| Méthode | Chemin | Accès | Rôle |
|---|---|---|---|
| POST | `/auth/connexion`, `/auth/renouvellement`, `/auth/deconnexion`, `/auth/mot-de-passe-oublie`, `/auth/nouveau-mot-de-passe`, `/auth/activation` | Public / cookie | Existant (fiche Isabelle) |
| GET | `/inscription/verifier?token=...` | Public + rate limit | Vérifie un lien d'inscription (actif, non expiré, quota restant) et renvoie formation/statut |
| POST | `/inscription` | Public + rate limit | Crée le compte participant depuis le formulaire (token, nom, prenom, email, telephone, motDePasse) |
| POST | `/auth/reactivation` (optionnel) | Public + rate limit | Réactive un compte auto-suspendu avec e-mail/mot de passe, ou renvoie un lien de réactivation |
| POST | `/liens-inscription` | ADMIN | Crée un lien (formationId, statutFormation, type, dateExpiration, maxUtilisations, emailInvite optionnel) et renvoie l'URL une seule fois |
| GET | `/liens-inscription` | ADMIN | Liste paginée des liens (statut, utilisation, expiration) |
| POST | `/liens-inscription/{id}/revoquer` | ADMIN | Désactive un lien |

**Détail `POST /inscription` :**
- Champs obligatoires : `token`, `nom`, `prenom`, `email`, `telephone`, `motDePasse` (8 caractères minimum).
- Normaliser le téléphone en E.164 ; valider le format ; calculer empreinte HMAC + chiffré AES-GCM.
- Vérifier l'unicité e-mail et téléphone. Si l'e-mail existe : 409 avec message clair invitant à se connecter ou à demander cette formation (selon le cas).
- Vérifier le lien (hachage, expiration, actif, quota) ; consommer une utilisation de façon atomique (verrou/`UPDATE ... WHERE utilisations < max_utilisations`).
- Créer `Utilisateur` PARTICIPANT `ACTIF` (ou `INVITATION_ENVOYEE` si vérification e-mail décidée), `Parcours` + `PeriodeParcours` VALIDE, `MembreGroupe` du groupe lié à la formation, `ParametresNotification` par défaut. Tout dans une transaction.
- Ne pas renvoyer le téléphone complet dans la réponse ; renvoyer le profil participant sans données privées inutiles.

### 5.2 Comptes, profil, annuaire

| Méthode | Chemin | Accès | Rôle |
|---|---|---|---|
| GET | `/participants` | ADMIN | Existant : liste paginée, filtres formationId/statut |
| POST | `/participants` | ADMIN | Existant (adapté : crée aussi téléphone ? facultatif pour création admin) |
| PATCH | `/participants/{id}/statut` | ADMIN | Existant : ACTIF / SUSPENDU_INACTIF (invalider jetons) |
| POST | `/participants/{id}/reinitialisation-mot-de-passe`, `/participants/{id}/invitation` | ADMIN | Existant |
| GET | `/moi/profil` | Connecté | Profil personnel (avatar, nom, prénom, bio, e-mail, téléphone masqué, formations/groupes, statut, préférences de notifications) |
| PATCH | `/moi/profil` | PARTICIPANT / MODERATEUR | Modifier prénom/nom, bio, téléphone (sous contrôle d'unicité) ; jamais l'e-mail comme nom d'utilisateur |
| PUT | `/moi/avatar` | Connecté | Téléverser/remplacer son avatar (image contrôlée, redimensionnée, sans EXIF, 5 Mo max) ; `DELETE` pour retirer |
| PATCH | `/moi/mot-de-passe` | Connecté | Changer le mot de passe (ancien + nouveau) |
| POST | `/moi/suspension` | PARTICIPANT | Suspendre son compte (confirmation mot de passe), invalider jetons, journaliser |
| POST | `/moi/suppression` | PARTICIPANT | Demander la suppression (confirmation mot de passe), programmer l'anonymisation à 30 jours |
| POST | `/moi/suppression/annuler` | PARTICIPANT | Annuler une demande avant échéance |
| GET | `/annuaire?filtre=MEMBRES\|MODERATEURS\|ADMINISTRATEURS\|EN_LIGNE&formationId=&page=` | Connecté | Liste paginée filtrée ; renvoie avatar, nom, prénom, bio courte, formations, rôle, `enLigne`, date d'inscription ; jamais téléphone/e-mail. **Aucun paramètre de recherche libre en v1.** |
| GET | `/membres/{id}` | Connecté | Profil public : avatar, nom, prénom, bio, formations/groupes, `enLigne`, date d'inscription, compteurs de contributions visibles ; jamais e-mail/téléphone ; 404 si inconnu |
| GET | `/membres/{id}/contributions?page=` | Connecté | Publications/commentaires de ce membre visibles par l'appelant (groupes communs uniquement ou admin) ; pas de Follow/Followers |
| GET | `/moi/demandes-adhesion` | PARTICIPANT | Mes demandes de formation |
| POST | `/moi/demandes-adhesion` | PARTICIPANT | Demander à rejoindre une formation/groupe (`groupeId`) |
| DELETE | `/moi/demandes-adhesion/{id}` | PARTICIPANT | Annuler une demande en attente |
| GET | `/demandes-adhesion?statut=EN_ATTENTE` | ADMIN | File des demandes |
| PATCH | `/demandes-adhesion/{id}` | ADMIN | Accepter/refuser (statut + motif facultatif) ; accepter crée parcours + membre groupe + notification |

### 5.3 Groupes, membres et modérateurs

| Méthode | Chemin | Accès | Rôle |
|---|---|---|---|
| GET | `/groupes` | Connecté | Mes groupes (participant/modérateur) ou tous (admin) ; compteur membres et en ligne par groupe |
| GET | `/groupes/{id}` | Membre / modérateur affecté / ADMIN | Détail : description, règles, image de couverture, image/vidéo de présentation, galerie, nombre de membres, membres en ligne, administrateurs et formateurs ; `prochainEvenement` éventuel |
| POST / PUT / DELETE | `/groupes` et `/groupes/{id}` | ADMIN | Créer/modifier/désactiver un groupe ; lier une formation ; page À propos |
| PUT | `/groupes/{id}/apropos` | ADMIN | Modifier description, image de présentation ou URL vidéo (choix exclusif ou indépendant), couverture |
| POST / DELETE | `/groupes/{id}/galerie`, `/galerie/{id}` | ADMIN | Ajouter/réordonner (max 6 images) ou retirer une image de la galerie |
| GET | `/groupes/{id}/membres?filtre=MEMBRES\|MODERATEURS\|ADMINISTRATEURS\|EN_LIGNE&page=` | Membre / modérateur affecté / ADMIN | Liste paginée des membres (avatar, nom, prénom, rôle, formations, en ligne) ; sans contact |
| GET / PUT | `/groupes/{id}/regles` | Lecture membre ; écriture ADMIN | Règles ordonnées |
| GET / POST / PATCH / DELETE | `/moderateurs`, `/moderateurs/{id}` | ADMIN | Créer un compte MODERATEUR temporaire + affectations groupe/module ; désactiver |
| GET | `/groupes/{id}/moderateurs` | Membre / ADMIN | Formateurs du groupe (nom, module, période) |

### 5.4 Publications, catégories, commentaires, likes

| Méthode | Chemin | Accès | Rôle |
|---|---|---|---|
| GET | `/categories` | Connecté | Catégories actives, ordonnées ; permission |
| POST / PUT / DELETE | `/categories`, `/categories/{id}` | ADMIN | Gérer les catégories (dont `permission`) |
| GET | `/publications` | Connecté | Fil global : publications des groupes de l'utilisateur + annonces globales ; filtres `groupeId`, `categorieId`, `epingle`, pagination |
| GET | `/groupes/{id}/publications` | Membre / modérateur affecté / ADMIN | Fil du groupe ; posts épinglés en premier |
| POST | `/publications` | PARTICIPANT membre / MODERATEUR affecté / ADMIN | Créer (multipart ou JSON + upload) : `titre` obligatoire, `contenu`, catégorie obligatoire, média/lien, ou `sondage` (`question`, 2 à 5 `options`) ; catégorie vérifiée ; `groupeId` NULL réservé ADMIN |
| GET | `/publications/{id}` | Membre du groupe ou auteur/ADMIN | Détail ; sondage avec options et résultats masqués avant vote ; 404/403 si pas d'accès |
| PATCH | `/publications/{id}` | Auteur (dans délai) / ADMIN | Modifier titre/texte/catégorie ; sondage non modifiable après premier vote ; modération |
| DELETE | `/publications/{id}` | Auteur / ADMIN | Suppression logique (statut SUPPRIMEE) |
| PATCH | `/publications/{id}/epingle` | ADMIN / MODERATEUR du groupe | Épingler/désépingler |
| POST | `/publications/{id}/sondage/vote` | Membre du groupe | Voter pour une option (`optionId`) ; un seul vote par membre ; refusé hors groupe, après clôture ou publication masquée ; renvoie les résultats |
| PATCH | `/publications/{id}/sondage/cloture` | Auteur / ADMIN / MODERATEUR du groupe | Clôturer le sondage (optionnel) |
| GET / POST | `/publications/{id}/commentaires` | Membre du groupe | Lister (paginé) / commenter |
| PATCH / DELETE | `/commentaires/{id}` | Auteur / ADMIN | Modifier / supprimer logiquement |
| PUT / DELETE | `/publications/{id}/jaime` | Membre du groupe | Ajouter / retirer un like (idempotent) |
| GET | `/publications/{id}/jaime` | Membre | Nombre de likes + si l'utilisateur a aimé |

### 5.5 Signalements, fichiers, ressources, calendrier

| Méthode | Chemin | Accès | Rôle |
|---|---|---|---|
| POST | `/signalements` | Connecté | Signaler publication, commentaire, membre ou message (motif + description) |
| GET | `/signalements?statut=...` | ADMIN / MODERATEUR (périmètre) | File de modération |
| PATCH | `/signalements/{id}` | ADMIN / MODERATEUR (périmètre) | Mettre EN_COURS, TRAITER (masquer contenu) ou REJETER ; tracer |
| GET | `/fichiers/{id}` | Selon le contenu | Télécharger/afficher un fichier après contrôle d'accès ; `Content-Disposition` adapté ; `nosniff` |
| GET | `/groupes/{id}/ressources` | Membre / modérateur affecté / ADMIN | Ressources visibles regroupées par module |
| POST | `/groupes/{id}/modules` | ADMIN | Créer un module |
| POST | `/modules/{id}/ressources` | ADMIN / MODERATEUR affecté au module | Ajouter une ressource (document ou lien) |
| PUT / DELETE | `/ressources/{id}` | ADMIN / MODERATEUR affecté au module | Modifier / supprimer |
| GET | `/calendrier?debut=&fin=&groupeId=&vue=MOIS\|LISTE` | Connecté | Événements de mes groupes (+ annonces globales), filtres date/groupe ; vue mois ou liste |
| GET | `/calendrier/prochain` | Connecté | Prochain événement à venir de mes groupes (pour la bannière du fil) ; `null` si aucun ; exclut les événements annulés/passés |
| GET | `/groupes/{id}/evenements` | Membre / modérateur affecté / ADMIN | Agenda du groupe |
| POST | `/groupes/{id}/evenements` | ADMIN / MODERATEUR affecté | Créer un événement (présentiel, lien externe, devoir) |
| PUT / DELETE | `/evenements/{id}` | ADMIN / MODERATEUR affecté | Modifier (y compris à tout moment) / annuler ; notifier les membres |
| GET | `/groupes/{id}/checklist-accueil` | Membre / modérateur affecté / ADMIN | Éléments actifs + progression de l'utilisateur courant |
| PUT / DELETE | `/moi/checklist-accueil/{elementId}` | Connecté | Cocher (éléments MANUEL uniquement) / décocher sa progression ; les autres validations sont automatiques |
| GET / POST / PUT / DELETE | `/admin/checklist-accueil`, `/admin/checklist-accueil/{id}` | ADMIN | Configurer les tâches d'accueil (titre, description, ordre, type, actif) |

### 5.6 Offres, notifications, messagerie

| Méthode | Chemin | Accès | Rôle |
|---|---|---|---|
| GET / POST / PUT / PATCH / DELETE | `/offres`, `/offres/{id}`, `/offres/{id}/cloture` | Lecture connecté ; écriture ADMIN | Existant (fiche Barry) ; ajouter PDF ; libellé « Clôturée » |
| POST | `/offres/{id}/document` | ADMIN | Téléverser le PDF de l'offre (PDF uniquement, 10 Mo max) |
| GET | `/offres/{id}/document` | Connecté | Télécharger le PDF |
| DELETE | `/moi/candidatures/**` | — | **À retirer / masquer** (candidature directe supprimée) |
| GET | `/moi/notifications?filtre=TOUT\|PUBLICATIONS\|COMMENTAIRES_MENTIONS\|OPPORTUNITES\|EVENEMENTS&nonLues=` | Connecté | Liste paginée des notifications, non lues en premier, filtres simples ; compteur non lu ; pas de recherche |
| PATCH | `/moi/notifications/{id}/lue` | Connecté | Marquer comme lue |
| POST | `/moi/notifications/tout-lire` | Connecté | Tout marquer comme lu (idempotent) |
| GET / PATCH | `/moi/parametres-notification` | PARTICIPANT / MODERATEUR | Inclure les nouvelles préférences (publications, événements, messages) |
| GET | `/moi/conversations` | Connecté (bêta) | Liste des conversations 1 à 1 : avatar, nom, `enLigne`, aperçu du dernier message, date, nombre de non lus ; tri par dernier message ; pas de recherche |
| POST | `/moi/conversations/tout-lire` | Connecté (bêta) | Marquer toutes les conversations comme lues |
| GET | `/moi/conversations/{utilisateurId}/messages?page=` | Connecté (bêta) | Historique paginé ; uniquement si l'utilisateur est participant de la conversation |
| POST | `/moi/conversations/{utilisateurId}/messages` | Connecté (bêta) | Envoyer un message (fallback REST) ; rate limit ; pas de pièce jointe |
| PATCH | `/moi/conversations/{utilisateurId}/lu` | Connecté (bêta) | Marquer les messages reçus comme lus |
| GET | `/moi/membres/{utilisateurId}/whatsapp` | Connecté | Renvoie un lien `wa.me` généré côté serveur ; ne renvoie jamais le numéro brut |
| WS | `/ws` (STOMP) | Connecté (bêta) | Messages temps réel : `/app/messages`, `/user/queue/messages` ; JWT dans CONNECT ; autorisation par conversation |

### 5.7 Endpoints à retirer ou masquer

| Endpoint / écran | Décision |
|---|---|
| `POST/PUT/DELETE /moi/parcours`, `PUT/DELETE /moi/periodes/{id}` | Retirer de l'API publique ; conserver `GET /moi/parcours`. |
| `GET /periodes`, `GET /periodes/{id}/attestation`, `PATCH /periodes/{id}/verification` | Retirer (vérification admin abandonnée). |
| Routes frontend `profil/declarer`, `admin/verifications` | Retirer du menu et des routes (ou rediriger). |
| `GET/POST/DELETE /moi/candidatures/**`, route `candidatures` | Retirer du menu et des routes ; ne pas supprimer la table `candidature`. |
| `/participants/importation` | Conserver côté code, masquer dans l'interface en v1 (phase 3). |

---

## 6. Parcours techniques détaillés

### 6.1 Rôle modérateur / formateur

- Créé par un ADMIN via `/moderateurs` : nom, prénom, e-mail, téléphone facultatif, mot de passe temporaire ou lien d'activation, groupes et modules affectés, `date_fin` facultative.
- L'utilisateur a `role = MODERATEUR` ; il n'est pas compté dans les statistiques de participation. Dans `/annuaire`, il apparaît uniquement via le filtre `MODERATEURS` (jamais dans `ADMINISTRATEURS`), avec un badge « Formateur / Modérateur » ; il figure aussi dans la liste des formateurs du groupe et dans « À propos ». Les comptes `ADMIN` apparaissent via le filtre `ADMINISTRATEURS`.
- Contrôles à chaque requête : rôle MODERATEUR + affectation active (`date_debut <= now <= date_fin` ou `date_fin NULL`) + module/groupe concerné.
- Un modérateur ne peut pas : gérer les comptes, voir les téléphones, publier des offres/annonces globales, créer des groupes/catégories, traiter les signalements de membres ou de messages privés.
- À la fin de l'affectation, l'accès est refusé (compte peut rester en base, désactivé ou statut suspendu).

### 6.2 Téléphone privé et WhatsApp

- Normalisation E.164 (ex. `+226...`), validation stricte.
- Stockage : `telephone_chiffre` (AES-GCM, clé en variable d'environnement, IV aléatoire) + `empreinte_telephone` (HMAC-SHA256 avec clé séparée) UNIQUE.
- Ne jamais exposer le téléphone dans un DTO public ; dans l'admin, afficher au mieux une version masquée (`+226 ** ** ** 12`) et ne déchiffrer que pour une action autorisée.
- `GET /moi/membres/{id}/whatsapp` vérifie que l'appelant est un participant actif, que la cible est un participant actif, et génère `https://wa.me/<numero_sans_plus>?text=<message encode>` côté serveur. La réponse contient uniquement l'URL, jamais le numéro seul.
- Aucun numéro dans les journaux, les messages d'erreur ou les notifications e-mail.
- Si le chef de projet choisit de ne pas activer WhatsApp en v1, l'endpoint peut être désactivé par configuration et l'entrée frontend reste « Bientôt ».

### 6.3 Fichiers et médias

- Limites proposées (à ajuster) : image 5 Mo (JPEG/PNG/WebP), document 10 Mo (PDF/DOCX/PPTX/XLSX), vidéo 30 Mo (MP4/WebM) ou lien externe ; PDF d'offre 10 Mo ; vidéo privilégier le lien externe.
- Vérifications : taille, extension, **type MIME réel** (magic bytes / Apache Tika), cohérence ; refus des exécutables/archives ; nom aléatoire UUID ; stockage hors webroot ; checksum SHA-256.
- Images : redimensionner (ex. max 1600 px de large), convertir en WebP/JPEG, retirer les métadonnées EXIF (Thumbnailator), générer une miniature.
- Téléchargement : passer par le contrôleur ou Nginx avec contrôle d'accès ; en-têtes `Content-Type` sûr, `X-Content-Type-Options: nosniff`, `Content-Disposition` (inline pour images, attachment pour documents) ; ne jamais servir un fichier directement depuis un dossier public.
- Suppression d'un contenu : suppression logique en base ; nettoyage physique des fichiers orphelins par tâche planifiée.
- Antivirus : ClamAV optionnel (prévoir 3–4 Go de RAM) ; sinon, limiter les types, isoler le stockage et scanner via un service si disponible. Ne jamais rendre un fichier exécutable.

### 6.4 Notifications

- Table générique `notification_utilisateur` : création en base dans la même transaction que l'action (ou après commit), affichage immédiat dans la cloche.
- Envoi e-mail **en arrière-plan** (`@Async`), avec 3 tentatives ; vérifier les préférences du participant avant l'envoi.
- **Publications** : ne pas envoyer un e-mail par publication. Créer la notification in-app selon préférence ; envoyer un **résumé** (par exemple toutes les 15 min ou une fois par heure/jour) pour les groupes suivis. Les annonces officielles ADMIN peuvent être envoyées immédiatement.
- **Événements** : rappel 24 h avant (et éventuellement 1 h avant) ; notification immédiate en cas de modification/annulation.
- **Offres** : conserver le comportement existant (nouvelle offre aux participants des formations validées, rappel 24 h avant échéance, favoris).
- **Messages** : notification in-app/e-mail selon préférence ; ne pas envoyer d'e-mail contenant le contenu sensible du message, seulement « Nouveau message de X » + lien.
- **Filtres de la cloche** : `TOUT`, `PUBLICATIONS`, `COMMENTAIRES_MENTIONS`, `OPPORTUNITES`, `EVENEMENTS` ; « tout marquer comme lu » idempotent ; pas de recherche libre en v1. Les types de `notification_utilisateur` sont mappés vers ces filtres côté service.
- Planificateur : `@Scheduled` toutes les 15 min pour expiration des offres, rappels, digest ; une fois par jour pour nettoyage (jetons, liens expirés, fichiers orphelins, anonymisation après 30 jours). Si plusieurs instances : ShedLock.

### 6.5 Chat bêta

- Fonctionnalité derrière un drapeau de configuration (ex. `app.fonctionnalites.chat-beta=true`) et badge « Bêta » côté frontend.
- Liste des conversations (`GET /moi/conversations`) : avatar, nom, indicateur `enLigne` (même règle que 6.7), aperçu du dernier message, date, compteur de non lus ; bouton « tout marquer comme lu » ; **pas de recherche** en v1 ; on démarre une conversation depuis la fiche membre (bouton Chat).
- REST pour l'historique et l'envoi de secours ; WebSocket/STOMP pour le temps réel :
  - authentification JWT au CONNECT ;
  - `/app/messages` reçoit `{destinataireId, contenu}` ; le serveur vérifie l'expéditeur, persiste le message, puis diffuse vers `/user/queue/messages` du destinataire et de l'expéditeur ;
  - taille max 2000 caractères ; rate limit (ex. 30–60 messages/min) ; pas de pièce jointe ; pas de groupe ; pas de blocage ;
  - message signalé → table `signalement` cible `MESSAGE` ; l'admin peut consulter le message signalé uniquement.
- Quitter la conversation ne supprime rien ; suppression logique possible (`masque_expediteur`/`masque_destinataire`).

### 6.6 Suspension et suppression de compte

- **Auto-suspension** : `POST /moi/suspension` avec confirmation du mot de passe → statut `SUSPENDU_INACTIF`, `suspendu_volontairement = TRUE`, invalidation des jetons de rafraîchissement. Réactivation par l'admin (`PATCH /participants/{id}/statut`) ou endpoint dédié avec mot de passe/lien e-mail.
- **Demande de suppression** : `POST /moi/suppression` avec confirmation du mot de passe → `suppression_demandee_le = now()`, statut `SUSPENDU_INACTIF`, jetons invalidés, notification admin. Annulation possible avant échéance (`POST /moi/suppression/annuler`).
- **Anonymisation** (tâche quotidienne après 30 jours) : e-mail remplacé par une adresse invalide unique, nom/prénom « Membre supprimé », téléphone effacé, avatar supprimé, bio effacée, mot de passe remplacé par un hachage aléatoire, jetons supprimés, paramètres supprimés ; messages privés supprimés ou anonymisés ; publications/commentaires conservés avec auteur anonyme (ou supprimés selon décision) ; entrée `journal_audit`.

### 6.7 Profils, annuaire et présence en ligne

- **Nom affiché** : `prenom` + `nom` ; aucune contrainte d'unicité, aucun `@handle` ; l'e-mail reste unique et n'est jamais affiché aux autres membres.
- **Profil personnel** : avatar (upload contrôlé, 5 Mo max, redimensionné, sans EXIF), bio (500 caractères max, texte échappé côté front), nom/prénom, téléphone masqué modifiable sous contrôle d'unicité. Pas de Follow/Followers, pas de points/niveaux.
- **Annuaire** : filtres `MEMBRES` (participants actifs/hors soi-même éventuellement), `MODERATEURS`, `ADMINISTRATEURS`, `EN_LIGNE`, et filtre `formationId` ; pagination 20/100 ; aucun paramètre de recherche libre. Les comptes `MODERATEUR` ne sont jamais classés dans `ADMINISTRATEURS`. Les téléphones/emails n'apparaissent dans aucun DTO public.
- **Profil public d'un membre** : avatar, nom, prénom, bio, formations/groupes, statut en ligne, date d'inscription, contributions (publications/commentaires visibles dans les groupes communs avec l'appelant, ou tous pour l'admin). Les contributions ne fuient jamais un groupe privé.
- **Présence** : `derniere_activite_le` mis à jour au plus toutes les 2 minutes (filtre/intercepteur sur requêtes authentifiées + heartbeat WebSocket) ; `enLigne = derniere_activite_le >= now() - 5 minutes`. Compteurs `membres` (membres actifs du groupe) et `enLigne` dans `GET /groupes`, `GET /groupes/{id}`, `GET /groupes/{id}/membres` et `/annuaire` ; l'horodatage exact n'est pas renvoyé. Prévoir index sur `derniere_activite_le`.

### 6.8 Page À propos, galerie, sondages et checklist

- **Page À propos** : admin uniquement ; description, image de couverture, image de présentation **ou** URL vidéo externe (schéma `http`/`https` uniquement, liste de domaines ou validation simple ; pas d'hébergement vidéo) ; galerie max 6 images (5 Mo max, formats image autorisés, redimensionnées/sans EXIF), légendes facultatives, ordre géré. Suppression d'une image de galerie : supprimer le lien puis nettoyer le fichier orphelin par tâche planifiée.
- **Sondages** : publication `type = SONDAGE` avec `sondage` lié ; question 3 à 300 caractères ; 2 à 5 options de 1 à 200 caractères ; un vote par membre (contrainte unique) ; options non modifiables après le premier vote ; vote autorisé seulement aux membres actifs du groupe (et modérateurs affectés), avant clôture ; résultats masqués aux votants tant qu'ils n'ont pas voté (sauf auteur/admin/modérateur du groupe) ; si publication masquée/supprimée, le sondage n'est plus accessible.
- **Checklist d'accueil** : éléments définis par l'admin (ou jeu par défaut) ; `MANUEL` coché par l'utilisateur, les types automatiques (`PROFIL_COMPLET`, `PREMIER_POST`, `PREMIER_COMMENTAIRE`, `AGENDA_CONSULTE`) sont marqués par le service lors de l'action correspondante ; progression unique par (`utilisateur_id`, `element_id`) ; pas de points, pas de classement, pas de notification aux autres.
- **Bannière du prochain événement** : `GET /calendrier/prochain` ou champ `prochainEvenement` du fil ; choisir le premier événement non annulé dont `debut >= now()` parmi les groupes de l'utilisateur + annonces globales ; renvoyer titre, début, lien externe ou lieu, type. Masquer si aucun.

---

## 7. Sécurité : checklist de mise en œuvre et de test

- [ ] Spring Security sans session, JWT accès 15 min, refresh 7 jours en cookie `HttpOnly`, `Secure`, `SameSite=Strict` (fiche Isabelle).
- [ ] Seuls les comptes `ACTIF` se connectent ; invalidation des jetons à la suspension, la suppression, le changement de mot de passe.
- [ ] BCrypt coût 12 ; mot de passe minimum 8 caractères ; jamais journalisé.
- [ ] Jetons d'activation/réinitialisation : aléatoires 32 octets, empreinte SHA-256 en base, usage unique, expiration (72 h / 1 h) ; limitation 3 demandes/heure/compte pour mot de passe oublié.
- [ ] Liens d'inscription : empreinte en base, expiration, quota atomique, révocation, rate limit par IP.
- [ ] Rate limiting Bucket4j : connexion, inscription, vérification de lien, publications, commentaires, signalements, uploads, chat.
- [ ] `@PreAuthorize` sur les contrôleurs + contrôles d'appartenance/possession dans les services pour chaque objet (groupe, publication, commentaire, ressource, événement, fichier, message).
- [ ] Ne jamais faire confiance au rôle ou à l'identifiant envoyé par le client : utiliser l'utilisateur du jeton.
- [ ] Validation Bean Validation sur tous les DTO (`record`), messages en français, longueurs maximales.
- [ ] Upload : types autorisés, taille, magic bytes, nom aléatoire, stockage isolé, en-têtes sûrs, suppression des EXIF, contrôle d'accès au téléchargement.
- [ ] Téléphone : chiffrement + empreinte unique ; jamais dans les DTO publics, journaux ou messages d'erreur.
- [ ] Journal d'audit pour les actions sensibles ; aucun mot de passe/jeton/donnée personnelle dans les logs applicatifs.
- [ ] CORS limité au front, HTTPS, en-têtes de sécurité, `nosniff`, `X-Frame-Options`/CSP côté Nginx.
- [ ] Vérifier les droits sur les nouveaux objets : galerie/À propos réservés ADMIN, sondage réservé aux membres du groupe, checklist limitée à sa propre progression, contributions limitées aux groupes communs, avatars servis avec contrôle d'accès ou stockage protégé.
- [ ] Aucun endpoint de recherche libre (globale/par groupe) ni de paramètre `q`/`search` non validé ; filtres bornés en liste blanche.
- [ ] Présence en ligne : pas d'exposition de l'horodatage exact ni de l'IP ; mise à jour limitée côté serveur.
- [ ] Tests 401/403 pour chaque groupe d'endpoints + tests d'accès croisés (IDOR) : participant d'un autre groupe → 403/404, modérateur hors module → 403, téléphone jamais présent dans les réponses.
- [ ] Dépendances : versions à jour, scan OWASP Dependency-Check / Dependabot, images Docker scannées (Trivy) si la CI le permet.
- [ ] Secrets uniquement en variables d'environnement ; aucune clé dans le dépôt.

---

## 8. Performance, fiabilité, exploitation

### 8.1 Performance

- Pagination Spring `Pageable` (20 par défaut, 100 max) sur toutes les listes : publications, commentaires, membres, annuaire, notifications, messages, signalements, ressources, événements.
- Éviter les requêtes dans les boucles (N+1) : `JOIN FETCH`/`@EntityGraph` pour formations, auteurs, fichiers, catégories.
- Index PostgreSQL listés en 3.2 ; vérifier avec `EXPLAIN ANALYZE` sur des données de test.
- Cache Caffeine court (30–60 s) pour catégories, groupes, offres ; vider le cache à chaque modification.
- Fichiers servis par Nginx/stockage objet ; compression gzip/brotli ; images WebP.
- Pool Hikari existant (20 connexions) ; à ajuster après test k6.
- WebSocket : limiter le nombre de connexions par utilisateur (1–2), messages courts, nettoyage des sessions.
- Tests k6 sur : connexion, `GET /offres`, `GET /publications`, `GET /groupes/{id}/publications`, téléchargement PDF, envoi de message. Objectif cahier des charges : 1 000 utilisateurs simultanés, 95 % < 3 s, < 1 % d'erreurs sur les offres.

### 8.2 Fiabilité

- Sauvegardes quotidiennes base + dossier de fichiers, 7 jours minimum, copie hors serveur ; tester la restauration avant mise en production et après ajout des médias.
- Envoi d'e-mails asynchrone avec 3 tentatives (existant) ; journaliser les échecs sans contenu sensible.
- Notifications : création idempotente, éviter les doublons ; digest en cas de volume.
- Transactions pour les opérations multi-tables (inscription, acceptation de demande, création de compte modérateur).
- Supervision : Actuator health, métriques, alertes disque (> 80 %), erreurs 5xx, échecs d'e-mails ; logs structurés avec identifiant de corrélation.
- Sauvegarde/restauration : ne jamais utiliser `docker compose down -v`.

### 8.3 Variables d'environnement à prévoir (à ajouter par Eldad, jamais dans Git)

- `PHONE_ENCRYPTION_KEY`, `PHONE_HMAC_KEY` (clés longues et distinctes) ;
- `APP_FICHIERS_DOSSIER` ou configuration S3 (`S3_ENDPOINT`, `S3_BUCKET`, `S3_ACCESS_KEY`, `S3_SECRET_KEY`) ;
- `APP_FICHIERS_TAILLE_MAX_IMAGE`, `..._DOCUMENT`, `..._VIDEO` (ou propriétés Spring) ;
- `APP_CHAT_BETA_ENABLED` (drapeau) ;
- éventuellement `FCM_PROJECT_ID` / clés Firebase si push activé plus tard ;
- conserver `JWT_SECRET`, `CORS_ORIGINES`, `MAIL_*`, `DB_*` existants.

### 8.4 Dépendances à proposer (validation Eldad obligatoire)

- Backend : `spring-boot-starter-websocket` ; `com.bucket4j:bucket4j-core` ; `org.apache.tika:tika-core` ; `net.coobird:thumbnailator` ; `net.javacrumbs.shedlock:shedlock-spring` + `shedlock-provider-jdbc-template` si plusieurs instances ; SDK S3 (`software.amazon.awssdk:s3`) si stockage S3 ; pas de dépendance Firebase en v1.
- Frontend : `@angular/cdk` si nécessaire ; `@angular/pwa` optionnel ; SDK Firebase Messaging seulement si push activé ; pas de grosse bibliothèque UI.
- Ne pas ajouter de dépendance sans l'accord d'Eldad et sans respecter les ajouts autorisés dans les fiches.

---

## 9. Frontend : navigation et écrans à prévoir

- **Public** : `/connexion`, `/inscription?token=...` (remplace le parcours d'activation pour les nouveaux liens), `/mot-de-passe-oublie`, `/nouveau-mot-de-passe` ; conserver `/activation` si d'anciens liens existent.
- **Participant / modérateur** : `/accueil` (fil global + bannière prochain événement + checklist d'accueil), `/groupes` (mes groupes avec compteur membres/en ligne), `/groupes/:id` avec onglets enfants `fil`, `classroom`, `calendrier`, `membres`, `apropos` (description, image/vidéo, galerie, membres, modérateurs, règles), `/opportunites` (ou renommer `/offres` en « Opportunités »), `/calendrier` (vues mois/liste, bouton Aujourd'hui), `/membres` (filtres Membres / Modérateurs / Administrateurs / En ligne, sans recherche), `/membres/:id` (profil public + contributions + bouton Chat), `/notifications` (filtres + tout marquer comme lu), `/profil` (avatar, bio, formations, paramètres), `/messages` (badge Bêta, liste + non lus + tout marquer comme lu), `/demandes` (mes demandes).
- **Admin** : `/admin/tableau-de-bord`, `/admin/participants`, `/admin/liens-inscription`, `/admin/demandes-adhesion`, `/admin/groupes` (dont édition page À propos/galerie), `/admin/categories`, `/admin/opportunites` (ou `/offres`), `/admin/moderateurs`, `/admin/signalements`, `/admin/calendrier`, `/admin/ressources`, `/admin/checklist-accueil`.
- **À retirer/masquer** : `/profil/declarer`, `/admin/verifications`, `/candidatures`.
- **Composant badge** : `Disponible`, `Bêta`, `Bientôt` ; pour « Bientôt », ouvrir une modale explicative (« Cette fonctionnalité arrive prochainement ») plutôt qu'un bouton mort.
- **Composants communautaires** : composer de publication (titre + texte, catégorie obligatoire, fichier/lien/vidéo/image, sondage), carte de publication avec sondage et résultats après vote, checklist d'accueil, bannière prochain événement, page À propos (image ou vidéo, galerie), carte de membre.
- **Sécurité front** : ne pas se fier aux gardes de route pour la sécurité ; masquer les actions non autorisées mais laisser l'API refuser. Échapper/sanitiser les contenus utilisateur, pas de `innerHTML` non contrôlé.
- **Mobile** : référence aux captures `06-mobile-IMG_*.png` ; navigation inférieure *Accueil / Chat / Notifications / Profil*, sélecteur de groupes en haut comme les communautés Skool, bouton retour, images lazy, squelettes de chargement, messages d'erreur clairs en français ; **pas de barre de recherche**.

---

## 10. Tests et critères d'acceptation

### 10.1 Tests par domaine

- **Inscription par lien** : lien valide, expiré (410), révoqué, quota atteint, e-mail déjà existant (409), téléphone déjà utilisé (409), formulaire invalide (400), création transactionnelle parcours + membre + paramètres, téléphone jamais dans la réponse publique.
- **Demandes d'adhésion** : création, doublon en attente (409), acceptation crée parcours + membre, refus avec motif, participant ne peut pas accepter, accès croisé.
- **Groupes/fils** : un participant ne voit pas les publications d'un groupe dont il n'est pas membre ; fil global limité à ses groupes + annonces globales ; pagination ; épingle en tête ; compteur membres/en ligne correct ; page À propos et galerie visibles seulement aux membres (écriture admin uniquement) ; image **ou** vidéo acceptée, URL invalide refusée, 6 images max.
- **Profils/annuaire/présence** : filtres Membres / Modérateurs / Administrateurs / En ligne fonctionnels ; un modérateur n'apparaît pas dans Administrateurs ; aucun e-mail/téléphone dans les réponses ; pas de `username` ; profil public limité aux contributions des groupes communs ; « en ligne » vrai seulement si activité < 5 min ; mise à jour d'activité limitée ; pas de recherche libre.
- **Publications** : titre obligatoire ; catégorie réservée refusée au participant/modérateur ; publication globale refusée au participant ; upload image/PDF/vidéo valide et invalide (type réel, taille) ; suppression logique ; like unique.
- **Sondages** : 2 à 5 options validées (1 ou 6 refusées) ; vote réservé aux membres du groupe ; impossible de voter deux fois ; résultats masqués avant vote puis visibles ; vote refusé après clôture ou publication masquée ; options non modifiables après premier vote ; suppression de la publication nettoie le sondage.
- **Checklist d'accueil** : éléments manuels cochables uniquement par leur utilisateur ; validations automatiques (profil, premier post/commentaire, agenda) ; progression isolée entre utilisateurs ; non-membre refusé ; pas de points ni de classement ; bannière affiche le prochain événement des groupes de l'utilisateur uniquement, masqué si aucun/annulé/passé.
- **Notifications/chat** : filtres de la cloche ; tout marquer comme lu idempotent ; liste des conversations avec non lus et point en ligne ; tout marquer comme lu ; pas de recherche de conversation.
- **Signalements/modération** : signalement en double évité ; modérateur ne traite que son groupe ; masquage d'une publication la retire du fil ; pas de blocage.
- **Offres** : PDF téléchargeable uniquement connecté ; offre expirée absente des offres ouvertes et affichée « Expirée » ; endpoints de candidature absents/403 ; filtres type/formation/statut sans recherche libre.
- **Classroom/calendrier** : modérateur limité à son module ; participant d'un autre groupe refuse ; événement en ligne sans lien refusé ; modification d'agenda notifie les membres ; vues mois/liste et bouton Aujourd'hui côté front.
- **Téléphone/WhatsApp** : numéro absent des DTO publics, journaux et annuaire ; endpoint WhatsApp renvoie une URL sans numéro brut ; utilisateur suspendu refusé.
- **Suspension/suppression** : suspension invalide les jetons ; suppression demande confirmation mot de passe ; anonymisation après échéance ; annulation possible avant.
- **Chat** : JWT requis sur WebSocket ; impossible d'écrire à soi-même ; historique limité aux deux participants ; rate limit ; signalement.
- **Sécurité** : 401 sans jeton, 403 pour participant sur endpoints admin, 403/404 pour accès croisé, 410 pour jetons expirés.
- **Charge** : k6 sur les endpoints clés ; import de 200 lignes (code existant) ; téléchargement de fichiers.

### 10.2 Critères de sortie d'une PR

- `.\mvnw verify` vert ; tests unitaires du service + tests d'intégration des endpoints (Testcontainers) ; description de PR en français expliquant chaque fichier ; aucune donnée personnelle dans les journaux ; migration décrite pour Eldad si nécessaire ; respect des conventions de nommage.

---

## 11. Ordre de mise en œuvre conseillé pour Claude

1. **Lire** `AGENTS.md`, le rapport principal, les fiches des autres membres ; vérifier l'état de `develop` et les contrats partagés (`ServiceJeton`, `ServiceEmail`, `OffrePublieeEvenement`).
2. **Préparer la migration avec Eldad** : lui fournir la description du modèle (section 3) et attendre la migration avant de coder les entités qui en dépendent.
3. **Comptes et inscription** : téléphone chiffré/empreinte, liens d'inscription, endpoint public `/inscription`, création transactionnelle parcours + membre + paramètres. Pas de colonne/username ; e-mail unique.
4. **Groupes et demandes** : entités/services/endpoints groupes, membres, demandes d'adhésion, règles ; page À propos (image/vidéo, galerie) ; compteur membres/en ligne ; contrôle d'accès centralisé `VerifierAccesGroupe`.
5. **Publications** : catégories, publications (titre + texte), médias, commentaires, likes, épinglage ; stockage fichiers local avec interface S3.
6. **Profils, annuaire et présence** : avatar, bio, filtres Membres/Modérateurs/Administrateurs/En ligne, profil public et contributions, mise à jour `derniere_activite_le`.
7. **Sondages** : tables, création dans la publication, vote, résultats masqués avant vote.
8. **Modération** : signalements, traitement admin/modérateur, journal d'audit.
9. **Offres** : PDF, « Clôturée », retrait de la candidature directe, filtres sans recherche ; conserver favoris/notifications d'offres.
10. **Rôle modérateur** : création, affectations groupe/module, permissions, filtre Modérateurs.
11. **Checklist d'accueil et bannière événement** : éléments/progression, validation automatique, endpoint prochain événement.
12. **Classroom et calendrier** : modules, ressources, événements, modification d'agenda, vues mois/liste, rappels.
13. **Notifications génériques** : table, préférences, cloche, filtres, tout marquer comme lu, e-mails asynchrones, digest.
14. **Profil et vie privée** : auto-suspension, demande de suppression, anonymisation planifiée, WhatsApp.
15. **Chat bêta** : liste des conversations, non lus, tout marquer comme lu, WebSocket/STOMP + REST + signalement, derrière un drapeau.
16. **Phase 3** : lien de recrutement, import UI, push, tests de charge finaux, documentation.
17. **Nettoyage frontend** : retirer les routes obsolètes, ajouter la navigation communauté (référence aux captures mobiles) et les badges.

---

## 12. Questions à trancher avant de coder (si le chef de projet n'a pas encore répondu)

Reprendre les hypothèses du chapitre 6 du rapport principal ; en cas de silence, appliquer les valeurs par défaut et l'indiquer dans la PR :

- groupe = formation (un groupe par formation, comme une communauté Skool) ;
- fil global = mes groupes + annonces ODC ;
- lien d'inscription = campagne avec quota/expiration, formulaire avec e-mail saisi ;
- demande d'autre formation = validation admin ;
- pas de nom d'utilisateur public : affichage nom + prénom, e-mail unique pour la connexion ;
- pas de barre de recherche globale ou par groupe : filtres simples ;
- modérateur temporaire par groupe/module, visible sous le filtre Modérateurs (jamais Administrateurs) ;
- chat bêta, WhatsApp plus tard ;
- notifications publications désactivées par défaut + digest ; filtres et « tout marquer comme lu » ;
- suppression = 30 jours puis anonymisation ;
- PDF d'offre = 1 fichier, 10 Mo ;
- catégories communes avec restriction par rôle ;
- statut « en ligne » = activité dans les 5 dernières minutes ;
- page À propos : image de présentation ou vidéo par lien externe + galerie 6 images max ;
- sondage : 2 à 5 options, un vote par membre, résultats après vote ;
- checklist d'accueil configurable avec validations automatiques et manuelles ;
- bannière = prochain événement à venir de mes groupes.

Toute décision différente doit être répercutée dans le modèle et les tests avant la PR correspondante.
