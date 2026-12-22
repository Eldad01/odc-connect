# Fiche de tâches : Isabelle

**Partie :** sécurité, connexion, activation du compte et mot de passe oublié (US 01 pour la connexion et l'activation, US 07).
**Branche :** `Isabelle` (elle existe déjà : ne pas la recréer).
**État au 17/12/2026 :** branche créée, aucun travail envoyé. Ta branche est en retard sur `develop` : commence par `git pull origin develop`.

Lis d'abord `AGENTS.md` à la racine du dépôt : ses règles s'appliquent à toutes les tâches.

---

## Message de départ à donner à ton IA

> Tu travailles sur le projet ODC CONNECT (API Spring Boot). Lis `AGENTS.md` à la racine, puis `docs/agents/isabelle.md`. Réalise uniquement la **tâche N** de cette fiche, en respectant les règles d'`AGENTS.md` et les exigences recopiées du cahier des charges. Inspire-toi du module Formations pour le style du code. Écris les tests demandés, vérifie que `.\mvnw verify` réussit, puis explique-moi simplement chaque fichier créé ou modifié.

(Remplace N par le numéro de la tâche.)

---

## Ajouts autorisés (et seulement ceux-là)

- `pom.xml` (noms des starters de Spring Boot 4, sans numéro de version) : `spring-boot-starter-security`, `spring-boot-starter-security-oauth2-resource-server` (JWT signé en HMAC-SHA256 avec `NimbusJwtEncoder` / `NimbusJwtDecoder`), et `spring-boot-starter-security-test` (scope test).
- `application.properties` : `app.jwt.secret=${JWT_SECRET}`.
- `.env.example` : `JWT_SECRET=a_remplacer_par_32_caracteres_au_moins`.
- Pour les tests : une valeur de test de `app.jwt.secret` dans `src/test/resources/application.properties` (jamais une vraie clé).

Préviens Eldad dans ta pull request : chacun devra ajouter `JWT_SECRET` dans son `.env`.

---

## Tâches (une tâche = une pull request, dans cet ordre)

### Tâche 1 : configuration de Spring Security et filtre JWT

- Sécurité sans session (`STATELESS`), CSRF désactivé pour l'API, CORS branché sur la `ConfigurationCors` existante.
- Jeton d'accès JWT signé HMAC-SHA256, valable **15 minutes**, contenant l'identifiant de l'utilisateur et son rôle (`ADMIN` ou `PARTICIPANT`).
- `@EnableMethodSecurity` pour permettre `@PreAuthorize` aux autres membres.
- Erreurs 401 (non connecté) et 403 (pas le droit) renvoyées dans le **format commun** de `ReponseErreur`, message en français.
- Adresses publiques : `/auth/connexion`, `/auth/activation`, `/auth/renouvellement`, `/auth/mot-de-passe-oublie`, `/auth/nouveau-mot-de-passe`, `/actuator/health`, `/swagger-ui/**`, `/v3/api-docs/**`.
- Droits par adresse (cahier des charges, section 3.5) :

| Adresse | Accès |
|---|---|
| `GET /formations`, `GET /offres/**` | connecté |
| `POST`, `PUT`, `PATCH`, `DELETE` sur `/formations/**` et `/offres/**` | ADMIN |
| `/participants/**`, `/statistiques`, `/periodes/**` (vérification des formations déclarées) | ADMIN, sauf `GET /periodes/{id}/attestation` : ADMIN ou propriétaire (contrôlé dans le service) |
| `/moi/**` (parcours, notifications, favoris, candidatures) | PARTICIPANT |
| `/auth/deconnexion` | connecté |

- Tests : une requête sans jeton reçoit 401 ; un PARTICIPANT sur `/statistiques` reçoit 403 ; un ADMIN y accède.

### Tâche 2 : version réelle de `ServiceJeton`

- Remplacer `ServiceJetonProvisoire` par une vraie implémentation de l'interface `ServiceJeton` (ne pas changer l'interface).
- Jeton aléatoire de **32 octets** (`SecureRandom`, encodé en Base64 URL), seule son **empreinte SHA-256** est enregistrée (colonne `valeur_hachee` de la table `jeton`).
- Durée selon le type : ACTIVATION 72 h, REINITIALISATION 1 h, RAFRAICHISSEMENT 7 jours.
- `consommerJeton` : jeton inconnu → 404 ou 400 ; expiré ou déjà utilisé → `LienExpireException` (410) ; sinon il est marqué utilisé.
- `invaliderJetons` : marque utilisés tous les jetons de ce type pour cet utilisateur.
- Tests unitaires de chaque cas.

### Tâche 3 : connexion, renouvellement et déconnexion

- `POST /auth/connexion` (e-mail, mot de passe) : seuls les comptes au statut **ACTIF** peuvent se connecter (RG 01, RG 04). Mot de passe vérifié avec BCrypt. Message d'erreur identique si l'e-mail ou le mot de passe est faux.
- Réponse : le jeton d'accès (15 min) dans le corps ; le **jeton de renouvellement** (7 jours, type RAFRAICHISSEMENT) dans un cookie `HttpOnly`, `Secure`, `SameSite=Strict`.
- `POST /auth/renouvellement` : lit le cookie, consomme l'ancien jeton, en crée un nouveau (remplacé à chaque usage) et renvoie un nouveau jeton d'accès.
- `POST /auth/deconnexion` : invalide les jetons de renouvellement de l'utilisateur et efface le cookie.
- Tests d'intégration des trois endpoints (compte actif, compte non actif, mauvais mot de passe).

### Tâche 4 : activation du compte (US 01)

- `POST /auth/activation` (jeton reçu par e-mail, nouveau mot de passe) : jeton ACTIVATION valide 72 h, à usage unique (410 au-delà, RG 03).
- Mot de passe : **8 caractères au minimum**, haché avec **BCrypt coût 12**, jamais écrit dans les journaux.
- Le compte passe de INVITATION_ENVOYEE à **ACTIF** ; création de ses paramètres de notification par défaut (table `parametres_notification`, tout activé).
- Tests : activation réussie, jeton expiré (410), jeton déjà utilisé (410), mot de passe trop court (400).

### Tâche 5 : mot de passe oublié (US 07)

- `POST /auth/mot-de-passe-oublie` (e-mail) : si le compte existe et est **ACTIF**, création d'un jeton REINITIALISATION (1 h) et appel de `ServiceEmail.envoyerMotDePasseOublie` avec le lien `<app.frontend.url>/nouveau-mot-de-passe?token=...`.
- **Réponse identique** (même code, même message), que l'adresse soit inscrite ou non.
- **3 demandes par heure au maximum** par compte (RG 10). Astuce : la table `jeton` n'a pas de date de création, mais un jeton REINITIALISATION dont la date d'expiration est dans le futur a été créé il y a moins d'une heure.
- `POST /auth/nouveau-mot-de-passe` (jeton, nouveau mot de passe) : jeton valable 1 h et à usage unique ; mêmes règles de mot de passe qu'à la tâche 4 ; les jetons de renouvellement existants sont invalidés.
- Tests de chaque critère ci-dessous.

### Tâche 6 : blocage après 5 échecs (après la migration V2)

**Attends qu'Eldad ait fusionné la migration V2** dans `develop` (colonnes `nombre_echecs` et `bloque_jusqua` de `utilisateur`), puis `git pull origin develop`.

- Après **5 échecs de connexion en 15 minutes**, le compte est bloqué **15 minutes** ; un succès remet le compteur à zéro.
- Pendant le blocage : refus avec un message clair, sans dire si le mot de passe était juste.
- Tests : 5 échecs → blocage ; connexion possible après 15 minutes.

### Tâche 7 : tests de sécurité et exemple pour l'équipe

- Tests des codes 401 et 403 pour chaque groupe d'adresses du tableau de la tâche 1.
- Un court paragraphe dans la description de la pull request montrant aux autres membres comment protéger un endpoint avec `@PreAuthorize("hasRole('ADMIN')")` et comment récupérer l'utilisateur connecté.

---

## Extraits du cahier des charges v2.1

**US 07 : Réinitialisation du mot de passe par le participant** (Participant, DEVRAIT)
En tant que participant de l'ODC, je veux réinitialiser moi-même mon mot de passe oublié depuis la page de connexion, afin de retrouver l'accès à mon compte sans attendre un administrateur.
1. La page de connexion doit proposer un lien « Mot de passe oublié » ; seul un compte « Actif » peut l'utiliser.
2. Après la saisie de son adresse e-mail, le participant doit recevoir en deux minutes au maximum un lien unique, valable une heure et utilisable une seule fois.
3. Le message affiché doit être identique, que l'adresse soit inscrite ou non, afin de ne pas révéler les comptes existants.
Test : étant donné un participant au compte « Actif » qui a oublié son mot de passe, quand il clique sur « Mot de passe oublié » et saisit son adresse, alors il reçoit en deux minutes au maximum un lien valable une heure pour créer un nouveau mot de passe.

**US 01 (ta partie : activation)**
2.2 L'invitation doit contenir un lien unique qui permet au participant de créer son mot de passe ; ce lien doit expirer après 72 heures.

**Règles de gestion**
- RG 01 : seuls les participants inscrits par un administrateur peuvent accéder à la plateforme.
- RG 03 : le lien d'activation est unique et expire 72 heures après son envoi.
- RG 04 : un compte a toujours l'un des trois statuts : « Invitation envoyée », « Actif » ou « Suspendu/Inactif ».
- RG 10 : le lien de réinitialisation du mot de passe est unique, à usage unique, et expire une heure après son envoi.

**Sécurité (section 4.2)**
- Contrôle d'accès : seuls les comptes créés par un administrateur et au statut « Actif » peuvent se connecter.
- Rôles : ADMIN et PARTICIPANT ; les droits sont vérifiés par l'API pour chaque endpoint.
- Session : jeton d'accès JWT valable 15 minutes ; jeton de renouvellement valable 7 jours, dans un cookie protégé, invalidé à la déconnexion ou à la suspension.
- Liens : activation (72 h) et réinitialisation (1 h) uniques et à usage unique ; seule leur empreinte est stockée ; 3 demandes par heure au maximum.
- Mots de passe : au moins 8 caractères, hachés avec BCrypt, jamais stockés ni écrits en clair.
- Attaques : compte bloqué 15 minutes après 5 échecs de connexion ; requêtes paramétrées ; CORS.
- Secrets : clés fournies par variables d'environnement, jamais enregistrées dans Git.

**Table `jeton` (déjà créée par V1)** : `id`, `utilisateur_id`, `type` (ACTIVATION, REINITIALISATION, RAFRAICHISSEMENT), `valeur_hachee` (64 caractères, unique), `date_expiration`, `utilise`.

---

## Avec les autres

- Jean-Jacques utilise ton `ServiceJeton` (invitation, réinitialisation par l'administrateur, suspension). Ne change pas l'interface.
- Les e-mails passent par `ServiceEmail` : tu utilises la version provisoire, Paré fournit la vraie (elle est branchée à la fusion).
- Plus tard, avec Eldad : mesure d'un pic de connexions pendant le test de charge (BCrypt est volontairement lent).
