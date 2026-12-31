# Brancher le frontend sur l'API, écran par écran

Ce guide relie chaque écran du prototype aux routes de l'API. Le détail des champs et les exemples JSON sont dans les
documents `docs/api-*.md` cités pour chaque écran. Toutes les adresses sont relatives à la base de l'API : `/api` en
production (nginx enlève ce préfixe), `http://localhost:8080` en développement.

## Règles communes

- **Connexion** : chaque appel envoie `Authorization: Bearer <jetonAcces>`. Sans jeton ou avec un jeton expiré : **401**.
  Un compte non actif reçoit **403**.
- **Renouvellement** : le jeton d'accès dure 15 minutes. `POST /auth/renouvellement` (sans corps, avec
  `withCredentials: true` pour envoyer le cookie) renvoie un nouveau jeton. À faire sur un 401, ou un peu avant
  `expireDans`.
- **Listes paginées** : `page` (à partir de 0) et `size` (20 par défaut, 100 au plus). Réponse : `content`,
  `totalElements`, `totalPages`, `number`.
- **Erreurs** : toujours le même format, `{ date, code, message, champs }` (`champs` seulement pour une erreur de
  validation : un message par champ). Afficher `message`, qui est en français.
- **Images et PDF protégés** : `<img src>` et `<a href>` n'envoient pas le jeton. Il faut charger le fichier avec
  `HttpClient` (`responseType: 'blob'`), puis l'afficher avec `URL.createObjectURL(blob)`, et appeler `revokeObjectURL`
  quand on quitte l'écran. Les réponses portent `Cache-Control: private, max-age=86400` et un `ETag` : en renvoyant
  `If-None-Match`, on reçoit **304** si le fichier n'a pas changé. Exemple Angular dans `docs/api-publications.md`.
- **ETag et 304** (`/messagerie/etat`, nouveaux messages, `/positions`) : garder l'`ETag` reçu et le renvoyer dans
  `If-None-Match`. Une réponse **304** veut dire « rien de nouveau » ; `HttpClient` la traite comme une erreur, il faut
  donc l'intercepter. Ne plus rien interroger quand `document.visibilityState === 'hidden'`.
- **Rôles affichés** : afficher `libelleRole` tel quel (Administrateur, Formateur référent, Formateur, Modérateur,
  Intervenant, Participant). Ce sont des libellés neutres, à ne pas accorder selon la personne.
- **Réservé aux admins** : `role` (dans la réponse de connexion) vaut `ADMIN` ou `PARTICIPANT`. Les boutons
  d'administration (par exemple « Événement ») ne s'affichent que pour `ADMIN` ; l'API répond **403** dans tous les cas.
- **Conversation indisponible** : une ancienne notification peut pointer vers une conversation de groupe, désactivée
  en v1. L'ouvrir donne **404** : le frontend affiche « Conversation indisponible » (`docs/hors-prototype.md`).

## Écrans ordinateur (D) et téléphone (M)

Les écrans de téléphone appellent les mêmes routes que leur équivalent sur ordinateur, avec les différences notées
dans chaque section.

| Téléphone | Ordinateur |
|---|---|
| M01 Accueil | D01 |
| M02 Classroom | D02 |
| M03 Communauté (À propos du groupe) | D03 |
| M04 Annuaire | D04 |
| M05 Carte (d'un groupe) | D05, toujours avec `groupe={id}` |
| M06 Profil public | D06 |
| M07 Notifications | D08 |
| M08 Messages privés (liste) | D09, liste |
| M09 Conversation privée | D09, conversation ouverte |
| M10 Composer | D07 |
| M11 Calendrier (d'un groupe) | D10, toujours avec `groupe={id}` |
| M12 Opportunités | D11 |
| M13 Inscription par lien | D13 |
| M14 Carte & présence | D15, sans les préférences de notification |
| M15 Détail publication | D16 |
| M16 Détail événement | D17 |
| M17 Détail opportunité | D18 |
| M18 Détail ressource | D19 |
| M19 Connexion | D20 |

Pas d'équivalent sur téléphone : D12 Tableau de bord admin, D14 Liens d'invitation, et les préférences de notification
de D15.

### D01 / M01 Accueil (`docs/api-accueil.md`)

| Bloc | Route | Champs utiles |
|---|---|---|
| « Commencez ici » (checklist) | `GET /accueil/checklist` | `etapes[]` (`code`, `terminee`), `nombreTerminees`, `total`, `prochaineEtape` |
| « En ligne maintenant » | `GET /communaute/presence` | `nombreEnLigne`, `nombreActifs`, `enLigne[]` (5 avatars) |
| Fil | `GET /publications?groupe=&categorie=&page=&size=` | voir D16 |
| Filtres du fil (« Tout 24 ») | `GET /publications/compteurs?groupe=` | nombre par catégorie |
| « Prochain événement » | `GET /evenements/a-venir?limite=1` | `titre`, `debut`, `fin`, `enCours`, `inscrit` |
| « Sondage de la semaine » | `GET /publications/sondage-en-cours?groupe=` | `sondage` (204 s'il n'y en a pas) |
| Encadré de la carte | `GET /positions/ma-zone` | `zone`, `nombre`, `partageActif` |
| Mes groupes | `GET /groupes` | `intitule`, `nombreMembres`, `nombreEnLigne`, `monRole` |

### D02 / M02 Classroom (`docs/api-classroom.md`)

- `GET /groupes/{id}/classroom` : `parcours`, `progression` (« 8 ressources sur 20 », pourcentage), `modules[]` avec leur
  état (`TERMINE`, `EN_COURS`, `A_VENIR`) et leurs ressources, `prochaineRessource` (bouton « Continuer »).
- `GET /groupes/{id}/classroom/recentes?limite=2` : « Ajoutée il y a 2 jours ».
- Gestion (admin, formateur, formateur référent du groupe ; **403** pour les autres) : `PUT`/`DELETE /groupes/{id}/classroom`,
  modules et ressources (multipart : parties `ressource` + `pdf`).

### D03 Groupe À propos / M03 Communauté (À propos du groupe) (`docs/api-groupes-medias.md`)

- `GET /groupes/{id}` : `intitule`, `formation`, `description`, `dateCreation`, `nombreMembres`, `nombreEnLigne`,
  `monRole`, `encadrement[]`, `banniere`, `video` (lien https, durée, auteur), `nombrePhotos`, `nombreRessources`.
- Bannière : `GET /groupes/{id}/banniere` (**blob**). Galerie : `GET /groupes/{id}/photos`, puis
  `GET /groupes/{id}/photos/{photoId}/image` (**blob**) pour chaque photo.
- Membres : `GET /groupes/{id}/membres?role=&enLigne=&page=`.
- Gestion des médias : admin et formateurs du groupe (`PUT`/`DELETE …/banniere`, `…/video`, `…/photos`).

### D04 / M04 Annuaire (`docs/api-messagerie.md`, section 2)

- `GET /membres?nom=&formation=&enLigne=&categorie=MEMBRES|MODERATEURS|ADMINISTRATEURS&tri=NOM|ACTIVITE&page=` :
  `nom`, `prenom`, `libelleRole`, `promotions`, `formationsValidees`, `enLigne`, `inactifDepuis`
  (`{ valeur, unite }`, jamais de date exacte).
- `GET /membres/compteurs?formation=` : onglets « Tous », « Membres », « Modérateurs », « Administrateurs », « En ligne ».

### D05 Carte / M05 Carte d'un groupe (`docs/api-carte.md`)

- À l'ouverture : `PUT /accueil/carte-visitee` (étape de la checklist).
- M05 montre la carte d'un groupe : toujours `groupe={id}` (**404** si je ne suis pas membre du groupe).
- Points : `GET /positions?filtre=TOUS|EN_LIGNE|MA_FORMATION|MA_VILLE&groupe=` **toutes les 5 s, avec `If-None-Match`**
  (304 sans changement). Champs : `latitude`, `longitude` (arrondies), `niveau` (zoom maximal), `zone`, `enLigne`,
  `depuis`.
- « Près de vous » : `GET /positions/pres-de-moi?limite=5` → `proximite` (`MEME_VILLE`, `MEME_REGION`, `MEME_PAYS`).
- Ma position, envoyée environ chaque minute, et seulement si le partage est actif : `POST /positions/moi/coordonnees`
  `{ latitude, longitude }`, **arrondies d'abord** au niveau choisi.
- **Le partage est désactivé par défaut** : proposer « Partager ma position » tant que `partageActif` est faux.

### D06 / M06 Profil public (`docs/api-messagerie.md`, section 2)

- `GET /membres/{id}` : `bio`, `ville`, `pays`, `membreDepuis`, `libelleRole`, `groupesCommuns[]` (rôle de l'autre,
  `nombreMembres`), `nombreContributions`, `nombreGroupes`, `relation`.
- `GET /membres/{id}/contributions?limite=3`.
- Bouton selon `relation` : `MEME_FORMATION`, `CONTACT` ou `ADMIN` → « Écrire »
  (`POST /messagerie/conversations/privees { utilisateurId }`) ; `AUCUNE` → « Demander le contact »
  (`POST /messagerie/demandes`, participants seulement) ; `DEMANDE_ENVOYEE` → « Demande envoyée » ; `MOI` → aucun.
- Signaler : `POST /signalements { membreId, categorie, details }`.

### D07 / M10 Composer (`docs/api-publications.md`)

- `GET /publications/categories` (les catégories réservées à l'admin, comme « Annonces ODC », sont refusées à un
  participant : **403**) et `GET /groupes` (où publier).
- Mentions : suggestions à partir de `GET /groupes/{id}/membres`.
- `POST /publications` : JSON, ou multipart avec les parties `publication`, `image` (JPG, PNG, WebP, 5 Mo) ou
  `fichier` (PDF, 10 Mo). **Une seule pièce jointe** : image, lien, sondage, vidéo (`videoUrl` en https) ou fichier.

### D08 / M07 Notifications (`docs/api-messagerie.md`, section 1)

- `GET /notifications?categorie=COMMENTAIRES|MENTIONS|MESSAGES|EVENEMENTS&nonLues=true&page=` : `type`, `lue`,
  `personne`, `groupe`, `publication`, `commentaire`, `evenement`, `conversationId`, `lienVisio`, `motif`. Le tableau
  « texte à afficher » est dans la doc.
- `GET /notifications/non-lues` (cloche), `PATCH /notifications/{id}/lue`, `POST /notifications/tout-lire`.
- `conversationId` vers une conversation de groupe → 404 → « Conversation indisponible ».

### D09 Messages / M08 Messages privés (liste), M09 Conversation privée (`docs/api-messagerie.md`, section 4)

- Badges : `GET /messagerie/etat` **toutes les 30 s, avec `If-None-Match`** (`messagesNonLus`, `notificationsNonLues`).
  Recharger la liste seulement si la version change.
- Liste : `GET /messagerie/conversations` (`titre`, `autre`, `enLigne`, `extrait`, `nonLus` « 99+ » au-delà de 99,
  `libelleRole`).
- Conversation ouverte : `GET /messagerie/conversations/{id}/messages` (30 derniers), `?avant={id}` (historique),
  `?apres={id}` **toutes les 5 s avec `If-None-Match`, seulement pour la conversation ouverte**.
- Envoyer : `POST …/messages { contenu }` ; lu : `POST …/lecture { dernierMessageId }` ; `POST /messagerie/tout-lire`.
- Mention « Lu » : `statutLecture` (`ENVOYE` ou `LU`) sur mes messages.
- Messages privés 1 à 1 seulement : les groupes et l'épinglage répondent 404 en v1.

### D10 Calendrier / M11 Calendrier d'un groupe (`docs/api-evenements.md`)

- `GET /evenements?mois=2027-01&groupe=` (vue du mois), `GET /evenements/a-venir?groupe=&limite=3`.
- M11 : toujours avec `groupe={id}`.
- Bouton « Événement » : **admins seulement** (`POST /evenements`).

### D11 / M12 Opportunités (`docs/api-offres.md`)

- `GET /offres?type=STAGE|EMPLOI|FORMATION&motCle=&formation=&mesFormations=&tri=RECENTES|DATE_LIMITE&page=&size=6`.
- `GET /offres/compteurs` (mêmes filtres) pour les onglets par type.
- Champs : `titre`, `organisation`, `typeContrat`, `lieu`, `duree`, `contrat`, `dateLimite`, `pdfDisponible`.

### D12 Tableau de bord admin, sans écran de téléphone (`docs/api-adhesions-admin.md`)

- `GET /admin/tableau-de-bord` : compteurs, `demandesEnAttente[]` (4 plus anciennes), `derniersSignalements[]`
  (avec `prioritaire`).
- Actions : `PATCH /demandes-adhesion/{id} { decision, motif }`, `PATCH /signalements/{id} { supprimerMessage }`.

### D13 / M13 Inscription par lien (`docs/api-invitations.md`)

- Le lien a la forme `<frontend>/inscription#jeton=<jeton>`. Lire le jeton dans `location.hash`, jamais dans l'adresse
  envoyée au serveur.
- `POST /invitations/verification { jeton }` : `groupe`, `formation`, `statutFormation`, `emailImpose`, `expireLe`,
  `secondesRestantes`. **410** si le lien est expiré, révoqué ou épuisé ; **404** s'il est inconnu.
- `POST /invitations/inscription { jeton, prenom, nom, email, telephone, motDePasse, charteAcceptee }` : connecte
  directement (même réponse que la connexion, session courte). **409** pour un e-mail ou un téléphone déjà utilisé,
  **429** avec `Retry-After` en cas de trop nombreux essais.
- Déjà connecté : `POST /invitations/rejoindre { jeton }`.

### D14 Liens d'invitation (admin), sans écran de téléphone (`docs/api-invitations.md`)

- `POST /invitations/liens { groupeId, statutFormation, type, dureeJours, utilisationsMax, emailInvite }` : `url`
  n'est donné **qu'une fois**, à afficher et copier tout de suite.
- `GET /invitations/liens?etat=ACTIF|EXPIRE|REVOQUE|EPUISE&page=` (`suffixe`, « utilisé 3 / 10 », `etat`) ;
  `POST /invitations/liens/{id}/revocation`.

### D15 Paramètres / M14 Carte & présence

- Notifications (D15 seulement, pas sur M14) : `GET`/`PATCH /notifications/preferences` (`offres`, `rappelsOffres`, `commentaires`, `mentions`,
  `messagesPrives`, `evenements`, `publicationsGroupes`, `confirmationLecture`).
- Position : `GET`/`PATCH /positions/reglages` (`active`, `niveau` QUARTIER, VILLE, PAYS ou CONTINENT, `visibilite`
  **Tous / Contacts / Choisis**, `destinataires` pour Choisis, `ceQueVoientLesAutres`). **Désactivé par défaut.**
- Profil : `GET`/`PATCH /moi/profil` (`bio`, `ville`, `pays`, `telephone` ; le téléphone est renvoyé masqué).

### D16 / M15 Détail publication (`docs/api-publications.md`)

- `GET /publications/{id}` : `auteur` (`libelleRole`), `categorie`, `groupe`, `titre`, `texte`, `image` (**blob**),
  `fichier` (**blob**), `video`, `lien`, `sondage`, `nombreJaime`, `jaime`, `enregistree`, `peutModifier`,
  `peutSupprimer`.
- `PUT`/`DELETE /publications/{id}/reaction`, `PUT`/`DELETE …/enregistrement`,
  `PUT /publications/{id}/sondage/vote { optionId }`.
- Commentaires : `GET /publications/{id}/commentaires?tri=RECENTS|ANCIENS|POPULAIRES`, `GET /commentaires/{id}/reponses`,
  `POST /publications/{id}/commentaires { texte, parentId, mentions }`, `PUT`/`DELETE /commentaires/{id}/reaction`,
  `DELETE /commentaires/{id}`.

### D17 / M16 Détail événement (`docs/api-evenements.md`)

- `GET /evenements/{id}` : `deroule[]`, `organisateur` (`libelleRole`), `placesRestantes`, `complet`, `enCours`,
  `inscriptionOuverte` (afficher « Je m'inscris » seulement si vrai), `inscrit`, `lienVisio` (seulement une fois inscrit),
  `lienVisioDisponibleApresInscription`.
- `POST`/`DELETE /evenements/{id}/inscription` (**409** si l'événement est complet ou déjà commencé).

### D18 / M17 Détail opportunité (`docs/api-offres.md`)

- `GET /offres/{id}` : `description`, `missions[]`, `competencesRequises`, `lienSite`, `emailContact`, `pdfDisponible`,
  `dateLimite`, `dateCloture`.
- `GET /offres/{id}/pdf` (**blob**). Pas de candidature directe : afficher le lien, l'e-mail ou le PDF.

### D19 / M18 Détail ressource (`docs/api-classroom.md`)

- `GET /ressources/{id}` : `type` (`VIDEO`, `PDF` ou `LIEN`), `url`, `dureeMinutes`, `pages`, `description`,
  `dateAjout`, `etat`, `ressourcesLiees`, `ressourceSuivante`, `formateurReferent`.
- PDF : `GET /ressources/{id}/pdf` (**blob**). `PUT`/`DELETE /ressources/{id}/terminee` (« Marquer comme terminé »).

### D20 / M19 Connexion (`docs/api-authentification.md`)

- `POST /auth/connexion { email, motDePasse, seSouvenirDeMoi }` : `jetonAcces`, `expireDans`, `role`, `prenom`, `nom`,
  plus le cookie de renouvellement. Avec `seSouvenirDeMoi: false`, la session dure 12 h ; sinon 7 jours.
- **503** avec `Retry-After` : serveur occupé. Attendre la durée indiquée, puis réessayer (6 essais au plus).
  **401** : e-mail ou mot de passe incorrect ; **423** : compte bloqué 15 minutes après 5 échecs.
- `POST /auth/mot-de-passe-oublie { email }`, `POST /auth/nouveau-mot-de-passe`, `POST /auth/activation`,
  `POST /auth/deconnexion`.

## Routes d'administration sans écran dans le prototype

| Domaine | Routes |
|---|---|
| Participants | `GET`/`POST /participants`, `POST /participants/importation`, `PATCH /participants/{id}/statut`, `POST /participants/{id}/reinitialisation-mot-de-passe`, `POST /participants/{id}/invitation` |
| Vérification des formations | `GET /periodes`, `GET /periodes/{id}/attestation`, `PATCH /periodes/{id}/verification` |
| Formations | `POST`, `PUT`, `DELETE /formations` |
| Offres (gestion) | `POST /offres` (JSON ou multipart `offre` + `pdf`), `PUT`, `PATCH`, `DELETE /offres/{id}`, `PATCH /offres/{id}/cloture`, `POST`/`DELETE /offres/{id}/pdf` |
| Groupes | `POST`, `PUT`, `DELETE /groupes`, `POST /groupes/{id}/membres`, `PATCH`/`DELETE /groupes/{id}/membres/{utilisateurId}` |
| Événements | `POST`, `PUT`, `DELETE /evenements` |
| Catégories de publication | `POST`, `PUT`, `DELETE /publications/categories` |
| Adhésions | `GET /demandes-adhesion?statut=` |
| Signalements | `GET /signalements?statut=OUVERT|TRAITE` |
| Modération de la messagerie | `DELETE /messagerie/messages/{id}` (`PATCH …/epingle` : 404 en v1) |
| Journal et statistiques | `GET /admin/journal?admin=&action=&typeCible=&du=&au=`, `GET /statistiques` |
