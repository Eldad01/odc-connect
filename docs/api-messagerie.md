# API de la messagerie

Ce document décrit les endpoints ajoutés avec la migration V5 : notifications, annuaire, demandes de contact, conversations et messages, partage de position, signalements. Il sert de référence au frontend Angular.

## Règles communes

**Connexion.** Chaque appel envoie l'en-tête `Authorization: Bearer <jetonAcces>`.
- Sans jeton, ou avec un jeton invalide ou expiré : **401**.
- Seuls les comptes **ACTIF** peuvent utiliser ces endpoints. Un compte invité ou suspendu reçoit **403** « Accès refusé : votre compte n'est pas actif. ».

**Rôles.**

| Adresses | Qui |
|---|---|
| `/notifications/**`, `/membres/**`, `/messagerie/**`, `/positions/**` | tout utilisateur connecté (ADMIN et PARTICIPANT) |
| `/moi/profil` | tout utilisateur connecté (les autres adresses `/moi/**` restent réservées aux participants) |
| `/messagerie/demandes/**` | PARTICIPANT seulement |
| `PATCH /messagerie/messages/{id}/epingle`, `DELETE /messagerie/messages/{id}` | ADMIN seulement |
| `POST /signalements` | tout utilisateur connecté |
| `GET /signalements`, `PATCH /signalements/{id}` | ADMIN seulement |

Un mauvais rôle reçoit **403**.

**Accès refusé = 404.** Une ressource à laquelle l'utilisateur n'a pas accès répond **404**, comme si elle n'existait pas. C'est le cas d'une conversation dont il n'est pas membre, de la notification d'un autre ou d'un message qu'il ne voit pas.

**Confidentialité.**
- Aucune réponse ne contient d'adresse e-mail. Les personnes sont toujours renvoyées sous la forme `{ "id", "nom", "prenom" }`, notée « personne » ci-dessous.
- Le serveur n'écrit jamais le contenu d'un message ni une position dans ses journaux.

**Listes paginées.** Paramètres `page` (à partir de 0) et `size` : 20 par défaut, 100 au maximum, une valeur plus grande est ramenée à 100. Le tri est imposé par le serveur ; le paramètre `sort` est ignoré.

```json
{
  "content": [ ... ],
  "totalElements": 42,
  "totalPages": 3,
  "size": 20,
  "number": 0,
  "first": true,
  "last": false
}
```

Les messages d'une conversation ne sont pas paginés de cette façon : ils sont lus par curseur (voir plus bas).

**Format des erreurs.** Le même pour toute l'API :

```json
{
  "date": "2026-12-24T10:15:00Z",
  "code": 400,
  "message": "Certains champs sont invalides.",
  "champs": [ { "champ": "destinataireId", "message": "L'identifiant du destinataire est obligatoire." } ]
}
```

`champs` n'apparaît que pour une erreur de validation. Un corps JSON illisible, ou une valeur d'énumération inconnue, répond 400 « Le corps de la requête est absent ou mal formé. ».

**Statut « en ligne ».**
- Chaque requête authentifiée, hors `/auth/**`, met à jour la dernière activité de l'utilisateur, au plus une fois par minute.
- Un membre est `enLigne` s'il a été actif il y a moins de **2 minutes**.
- Le frontend n'a rien à appeler pour cela : ses requêtes habituelles suffisent.

**Dates.** Heure locale du serveur, sans fuseau, au format ISO (par exemple `2026-12-24T10:15:00`, parfois avec des fractions de seconde).

---

## 1. Notifications

Les notifications d'offres, de la messagerie et de la communauté (commentaires, mentions, événements, publications,
signalements) sont réunies ici, avec leur état lu ou non lu. L'ancien `GET /moi/notifications` ne change pas : il
renvoie toujours seulement les notifications d'offres.

### Les types et le texte à afficher

`personne` est l'acteur : la personne qui a écrit, mentionné, organisé ou traité (id, nom, prénom, **jamais
l'e-mail**). Les champs sans objet valent `null`.

| Type | Quand | Texte à afficher (exemple) | Champs utiles | Écran à ouvrir |
|---|---|---|---|---|
| `NOUVELLE_OFFRE` | offre publiée pour une de mes formations | « Nouvelle offre : Stage développeur Java » | `offreId`, `titreOffre` | détail de l'offre |
| `RAPPEL` | 24 h avant la date limite d'une offre | « Plus que 24 h pour postuler : … » | `offreId`, `titreOffre` | détail de l'offre |
| `NOUVEAU_MESSAGE` | message privé (une seule non lue par conversation) | « Awa vous a écrit » | `personne`, `conversationId` | la conversation |
| `DEMANDE_CONTACT` | demande de contact reçue | « Awa souhaite échanger avec vous » | `personne` | onglet Demandes |
| `DEMANDE_ACCEPTEE` | ma demande est acceptée | « Awa a accepté votre demande » | `personne` | la conversation |
| `COMMENTAIRE` | commentaire sur ma publication, ou réponse à mon commentaire | « Moussa a commenté : « Qui connaît Angular ? » » | `personne`, `publication`, `commentaire`, `groupe` | la publication |
| `MENTION` | on m'a mentionné (publication ou commentaire) | « Moussa vous a mentionné dans Full Stack 2026 » | `personne`, `publication`, `commentaire` (null pour une publication), `groupe` | la publication |
| `NOUVELLE_PUBLICATION` | publication dans un de mes groupes, ou annonce de l'ODC | « Nouvelle publication de Moussa dans Full Stack 2026 » | `personne`, `publication`, `groupe` (null : toute la communauté) | la publication |
| `NOUVEL_EVENEMENT` | événement que je peux voir | « L'atelier « Atelier Angular » est ouvert aux inscriptions » | `evenement`, `groupe`, `personne` (organisateur) | l'événement |
| `INSCRIPTION_EVENEMENT` | mon inscription est confirmée | « Inscription confirmée : Atelier Angular » + bouton « Rejoindre » si `lienVisio` | `evenement`, `lienVisio` | l'événement |
| `RAPPEL_EVENEMENT` | 24 h avant le début d'un événement où je suis inscrit | « Demain : Atelier Angular » | `evenement` | l'événement |
| `EVENEMENT_MODIFIE` | date, heure, format, lieu ou lien Visio changés | « Atelier Angular a changé : vérifiez la date et le lieu » | `evenement` | l'événement |
| `EVENEMENT_ANNULE` | événement supprimé | « Atelier Angular a été annulé » | `evenement.titre` (`evenement.id` vaut `null`) | aucun lien |
| `SIGNALEMENT_TRAITE` | mon signalement a été traité | « Votre signalement a été traité. Merci. » | `signalementId` | aucun lien |
| `ADHESION_ACCEPTEE` | ma demande pour rejoindre un groupe est acceptée (lot 10) | « Admin ODC a accepté votre demande de rejoindre Full Stack 2026 » | `personne` (l'administrateur), `groupe` | le groupe |
| `ADHESION_REFUSEE` | ma demande est refusée (lot 10) | « Votre demande pour rejoindre Full Stack 2026 n'a pas été acceptée. » + « Motif : … » si `motif` | `groupe`, `motif` (peut valoir `null`) | aucun lien |

**Champs ajoutés (lot 9)** à chaque notification :

| Champ | Contenu |
|---|---|
| `groupe` | `{ id, intitule }` |
| `publication` | `{ id, extrait }` : le titre de la publication, sinon le début de son texte (120 caractères au plus) |
| `commentaire` | `{ id, extrait }` ; `extrait` vaut `null` si le commentaire a été supprimé |
| `evenement` | `{ id, titre, debut }` ; après une annulation, seul `titre` est rempli |
| `signalementId` | le signalement traité |
| `lienVisio` | seulement pour `INSCRIPTION_EVENEMENT`, si la personne est encore inscrite |

### Qui est notifié

- **Jamais soi-même** : on n'est pas notifié de sa propre action (seule exception : la confirmation de sa propre
  inscription, `INSCRIPTION_EVENEMENT`).
- **Seulement ceux qui voient l'élément**, avec un compte ACTIF : membres du groupe pour un élément de groupe, tous les
  comptes pour un élément de toute la communauté ; un administrateur voit les publications de tous les groupes.
- **Une seule notification par personne et par commentaire** : la personne mentionnée dans un commentaire reçoit
  `MENTION` et pas `COMMENTAIRE` ; l'auteur d'une publication qui est aussi l'auteur du commentaire auquel on répond
  reçoit une seule `COMMENTAIRE`.
- **Événements** :
  - `NOUVEL_EVENEMENT` : ceux qui voient l'événement ;
  - `INSCRIPTION_EVENEMENT`, `EVENEMENT_MODIFIE` et `EVENEMENT_ANNULE` : les inscrits ;
  - une correction du titre, de la description ou du déroulé ne notifie personne ;
  - `RAPPEL_EVENEMENT` : 24 h avant le début, une seule fois par inscription. Pas de rappel pour une inscription
    faite moins de 24 h avant le début (la confirmation suffit). Si l'heure change, la règle s'applique de nouveau
    avec la nouvelle heure.
- **Annonces ODC** (catégorie réservée à l'administrateur) : notifiées à tous ceux qui les voient, même si la
  préférence « nouvelles publications » est coupée.
- Les notifications sont créées **en arrière-plan, juste après** l'action (quelques dixièmes de seconde) : une erreur
  de notification n'annule jamais l'action.

### Préférences

| Préférence | Par défaut | Types concernés |
|---|---|---|
| `offres` | activée | `NOUVELLE_OFFRE` (et l'e-mail des offres) |
| `rappelsOffres` | activée | `RAPPEL` |
| `commentaires` | activée | `COMMENTAIRE` |
| `mentions` | activée | `MENTION` |
| `messagesPrives` | activée | `NOUVEAU_MESSAGE` (le nombre de messages non lus de la messagerie ne change pas) |
| `evenements` | activée | `NOUVEL_EVENEMENT`, `RAPPEL_EVENEMENT` |
| `publicationsGroupes` | **coupée** | `NOUVELLE_PUBLICATION` (sauf les annonces de l'ODC) |
| `confirmationLecture` | activée | pas une notification : la confirmation de lecture de la messagerie (même réglage que `/messagerie/parametres`) |

`INSCRIPTION_EVENEMENT`, `EVENEMENT_MODIFIE`, `EVENEMENT_ANNULE`, `DEMANDE_CONTACT`, `DEMANDE_ACCEPTEE`,
`SIGNALEMENT_TRAITE`, `ADHESION_ACCEPTEE` et `ADHESION_REFUSEE` sont toujours envoyées. Les deux dernières
n'appartiennent à aucune catégorie du filtre `categorie` : elles apparaissent sous « Toutes ».

Lot 10 : chaque notification a aussi le champ `motif` (motif du refus pour `ADHESION_REFUSEE`, sinon `null`).

### GET /notifications/preferences

Rôle : tout utilisateur connecté (ADMIN compris). Une seule route pour l'écran des réglages (D15, D08).

```json
{
  "offres": true, "rappelsOffres": true, "commentaires": true, "mentions": true,
  "messagesPrives": true, "evenements": true, "publicationsGroupes": false, "confirmationLecture": true
}
```

### PATCH /notifications/preferences

Rôle : tout utilisateur connecté. Seuls les champs envoyés changent ; réponse **200** avec toutes les préférences.

```json
{ "publicationsGroupes": true, "mentions": false }
```

Ce sont les mêmes réglages que `GET` et `PATCH /moi/parametres-notification` (`offres` = `notificationsActives`,
`rappelsOffres` = `rappelsActifs`) et `/messagerie/parametres` (`confirmationLecture`), qui ne changent pas.

### GET /notifications

Rôle : tout utilisateur connecté.

- Paramètres (facultatifs) :
  - `nonLues=true` pour ne garder que les non lues ;
  - `categorie` : `COMMENTAIRES`, `MENTIONS`, `MESSAGES` (`NOUVEAU_MESSAGE`, `DEMANDE_CONTACT`, `DEMANDE_ACCEPTEE`)
    ou `EVENEMENTS` (les 5 types d'événement) ; se combine avec `nonLues`. Sans catégorie : toutes ;
  - `page` et `size`.
- Ordre : la notification la plus récente d'abord.
- Réponse : **200**, une page de notifications. Catégorie inconnue : **400**.

```json
{
  "content": [
    {
      "id": 52, "type": "INSCRIPTION_EVENEMENT", "lue": false, "dateEnvoi": "2027-01-10T14:02:11",
      "offreId": null, "titreOffre": null,
      "personne": { "id": 1, "nom": "ODC", "prenom": "Admin" },
      "conversationId": null,
      "groupe": { "id": 3, "intitule": "Full Stack 2026" },
      "publication": null, "commentaire": null,
      "evenement": { "id": 9, "titre": "Atelier Angular", "debut": "2027-01-15T14:00:00" },
      "signalementId": null,
      "lienVisio": "https://meet.exemple.com/atelier-angular"
    },
    {
      "id": 48, "type": "COMMENTAIRE", "lue": false, "dateEnvoi": "2027-01-10T09:30:00",
      "offreId": null, "titreOffre": null,
      "personne": { "id": 8, "nom": "Sawadogo", "prenom": "Moussa" },
      "conversationId": null,
      "groupe": { "id": 3, "intitule": "Full Stack 2026" },
      "publication": { "id": 21, "extrait": "Qui connaît Angular ?" },
      "commentaire": { "id": 77, "extrait": "Moi ! Je t'envoie un lien." },
      "evenement": null, "signalementId": null, "lienVisio": null
    },
    {
      "id": 40, "type": "EVENEMENT_ANNULE", "lue": true, "dateEnvoi": "2027-01-08T18:00:00",
      "offreId": null, "titreOffre": null,
      "personne": { "id": 1, "nom": "ODC", "prenom": "Admin" },
      "conversationId": null, "groupe": null, "publication": null, "commentaire": null,
      "evenement": { "id": null, "titre": "Rencontre alumni", "debut": null },
      "signalementId": null, "lienVisio": null
    }
  ],
  "totalElements": 3, "size": 20, "number": 0
}
```

### GET /notifications/non-lues

Rôle : tout utilisateur connecté.

- Donne le nombre de notifications non lues, pour le badge.
- Réponse : **200** `{ "nombre": 3 }`.

### PATCH /notifications/{id}/lue

Rôle : tout utilisateur connecté.

- Pas de corps.
- Réponse : **200**, la notification marquée lue (même format que dans la liste).
- Erreur : **404** si la notification n'existe pas ou appartient à un autre.

### POST /notifications/tout-lire

Rôle : tout utilisateur connecté.

- Pas de corps.
- Réponse : **200** `{ "nombre": 2 }`, soit le nombre de notifications qui viennent de passer à lue, tous types
  confondus.

---

## 2. Annuaire

### GET /membres

Rôle : tout utilisateur connecté. Liste les comptes **ACTIF**, triés par nom puis prénom. L'utilisateur connecté y figure aussi.

| Paramètre | Effet |
|---|---|
| `formation` | identifiant d'une formation : seulement les participants qui l'ont **validée** (au moins une période VALIDE) |
| `enLigne=true` | seulement les membres en ligne |
| `role` | `ADMIN` ou `PARTICIPANT` ; une autre valeur répond 400 |
| `nom` | début du nom **ou** du prénom, sans tenir compte des majuscules |
| `categorie` (lot 11) | `MEMBRES`, `MODERATEURS` ou `ADMINISTRATEURS` (voir plus bas) ; une autre valeur répond 400 |
| `tri` (lot 11) | `NOM` (par défaut : nom, prénom, id) ou `ACTIVITE` (le plus récemment actif d'abord, les comptes jamais actifs à la fin, puis nom, prénom et id) ; une autre valeur répond 400 |
| `page`, `size` | pagination |

Tous les filtres se combinent. Avec `formation`, seuls les participants restent (comme avant le lot 11).

Réponse **200** :

```json
{
  "content": [
    {
      "id": 7, "nom": "Ouédraogo", "prenom": "Awa", "role": "PARTICIPANT",
      "formationsValidees": [ { "id": 2, "intitule": "Développement web" } ],
      "enLigne": false, "inactifDepuis": { "valeur": 3, "unite": "HEURES" },
      "roleAffiche": "FORMATEUR_REFERENT", "libelleRole": "Formateur référent",
      "promotions": [ "Full Stack 2025", "Full Stack 2026" ]
    }
  ],
  "totalElements": 1, "size": 20, "number": 0
}
```

**Rôle affiché (lot 11)** : `ADMINISTRATEUR` pour un compte ADMIN ; sinon le plus haut rôle de la personne dans
ses groupes, dans cet ordre : `FORMATEUR_REFERENT` > `FORMATEUR` > `MODERATEUR` > `INTERVENANT` ; sinon
`PARTICIPANT`. `libelleRole` est le texte à afficher (« Formateur référent »…). `promotions` : les intitulés de
tous ses groupes, par ordre alphabétique.

**Catégorie (lot 11)**, une seule par personne :

| `categorie` | Qui |
|---|---|
| `ADMINISTRATEURS` | comptes ADMIN |
| `MODERATEURS` | participants qui ont au moins un rôle Modérateur, Formateur, Formateur référent ou Intervenant dans un groupe |
| `MEMBRES` | les autres participants |

### GET /membres/compteurs (lot 11)

Rôle : tout utilisateur connecté. Paramètre facultatif `formation`. Les compteurs portent sur **exactement les
mêmes comptes** que `GET /membres` avec la même formation : `tous` vaut le `totalElements` de la liste.

```json
{ "tous": 328, "membres": 318, "moderateurs": 6, "administrateurs": 4, "enLigne": 12 }
```

`tous = membres + moderateurs + administrateurs`. `enLigne` n'est pas une catégorie : il compte les comptes
en ligne parmi `tous`. Le code n'a pas de réglage pour masquer son statut en ligne : il sera décidé au lot 12.

La date exacte de dernière activité n'est jamais renvoyée. `inactifDepuis` indique depuis combien de temps le membre n'a pas été actif, arrondi vers le bas, pour afficher par exemple « vu il y a 3 h » :

| Temps écoulé | `inactifDepuis` |
|---|---|
| en ligne (actif depuis moins de 2 minutes) ou jamais actif | `null` |
| moins d'1 heure | `{ "valeur": 2 à 59, "unite": "MINUTES" }` |
| de 1 heure à moins de 24 heures | `{ "valeur": 1 à 23, "unite": "HEURES" }` |
| 24 heures et plus | `{ "valeur": 1 et plus, "unite": "JOURS" }` |

### GET /membres/{id}

Rôle : tout utilisateur connecté.

Renvoie les mêmes informations que la liste, plus :
- `membreDepuis` : la date de création du compte ;
- `relation` : la relation avec l'utilisateur connecté ;
- `bio`, `ville`, `pays` : le profil rempli par le membre (`null` s'il ne l'a pas rempli) ;
- `groupesCommuns` : les groupes (promotions) dont nous sommes tous les deux membres, avec le `role` de **l'autre** personne dans chacun (`MEMBRE`, `MODERATEUR`, `FORMATEUR`, `FORMATEUR_REFERENT` ou `INTERVENANT`), triés par intitulé, et (lot 14) `nombreMembres`, le nombre de membres au compte actif du groupe. Liste vide s'il n'y en a aucun, et sur son propre profil (`relation` = `MOI`) ;
- (lot 14) `roleAffiche` et `libelleRole` : le rôle affiché, avec la même règle que l'annuaire (Administrateur, sinon le plus haut rôle dans ses groupes, sinon Participant) ;
- (lot 14) `nombreContributions` : le nombre de ses publications que **l'utilisateur connecté** peut voir (« Contributions · 12 ») ; un administrateur les voit toutes ;
- (lot 14) `nombreGroupes` : le nombre de groupes dont le membre fait partie.

Le téléphone n'apparaît jamais ici (ni dans aucune réponse vue par un autre membre).

| `relation` | Sens | Bouton à afficher |
|---|---|---|
| `MOI` | son propre profil | aucun |
| `ADMIN` | l'un des deux est administrateur | « Écrire » |
| `MEME_FORMATION` | deux participants qui ont validé une même formation | « Écrire » |
| `CONTACT` | une demande de contact a été acceptée | « Écrire » |
| `DEMANDE_ENVOYEE` | ma demande attend sa réponse | « Demande envoyée » (désactivé) |
| `DEMANDE_RECUE` | sa demande attend ma réponse | « Accepter » / « Refuser » |
| `AUCUNE` | aucune des relations précédentes (y compris après un refus) | « Demander le contact » |

Réponse **200** :

```json
{
  "id": 9, "nom": "Sawadogo", "prenom": "Ben", "role": "PARTICIPANT",
  "formationsValidees": [],
  "enLigne": false, "inactifDepuis": { "valeur": 2, "unite": "JOURS" },
  "membreDepuis": "2026-03-01T09:00:00",
  "relation": "AUCUNE",
  "bio": "Formateur Java, passionné de data.",
  "ville": "Ouagadougou", "pays": "Burkina Faso",
  "groupesCommuns": [
    { "id": 4, "intitule": "Full Stack 2026", "role": "FORMATEUR_REFERENT", "nombreMembres": 32 }
  ],
  "roleAffiche": "FORMATEUR_REFERENT", "libelleRole": "Formateur référent",
  "nombreContributions": 12, "nombreGroupes": 2
}
```

Erreur : **404** si le membre n'existe pas ou si son compte n'est pas actif.

### GET /moi/profil

Rôle : tout utilisateur connecté (ADMIN compris). Renvoie mon profil. Le téléphone n'est jamais renvoyé en clair : `telephoneMasque` montre ses 2 premiers et ses 2 derniers chiffres, sans le « + » (`null` si je n'en ai pas).

Réponse **200** :

```json
{
  "id": 7, "nom": "Ouédraogo", "prenom": "Awa", "email": "awa@exemple.com", "role": "PARTICIPANT",
  "bio": "Développeuse web.", "ville": "Ouagadougou", "pays": "Burkina Faso",
  "telephoneMasque": "22 •• •• 56"
}
```

### PATCH /moi/profil

Rôle : tout utilisateur connecté (ADMIN compris). Modifie mon profil ; la réponse est la même que `GET /moi/profil`.

```json
{ "bio": "Développeuse web.", "ville": "Ouagadougou", "pays": "Burkina Faso", "telephone": "+226 70 12 34 56" }
```

- Seuls les champs envoyés changent : un champ absent (ou `null`) garde sa valeur.
- Une chaîne vide (`""`) efface le champ.
- Les espaces autour des textes sont retirés.
- `bio` : 500 caractères au plus ; `ville` et `pays` : 100 au plus.
- `telephone` : les espaces sont retirés, puis il faut 8 à 15 chiffres, avec un « + » facultatif au début (ex. `+22670123456`). Un même numéro ne peut appartenir qu'à un seul compte.

| Code | Cas |
|---|---|
| **200** | profil modifié |
| **400** | `bio`, `ville` ou `pays` trop long (champ en erreur dans `champs`), ou téléphone invalide |
| **409** | « Ce numéro de téléphone est déjà utilisé. » (le message ne dit pas par qui) |

---

## 3. Demandes de contact (PARTICIPANT seulement)

Aucune demande n'est nécessaire entre deux participants qui ont validé une même formation, ni avec un administrateur : ils peuvent s'écrire directement.

### POST /messagerie/demandes

Corps :

```json
{ "destinataireId": 9 }
```

Réponse **201**, avec l'en-tête `Location: /messagerie/demandes/5` :

```json
{
  "id": 5,
  "demandeur":    { "id": 7, "nom": "Ouédraogo", "prenom": "Awa" },
  "destinataire": { "id": 9, "nom": "Sawadogo",  "prenom": "Ben" },
  "statut": "EN_ATTENTE",
  "dateDemande": "2026-12-24T10:20:00",
  "dateReponse": null
}
```

- Le destinataire reçoit une notification `DEMANDE_CONTACT`.
- Une demande **refusée** peut être renvoyée : la même demande (même `id`) repasse `EN_ATTENTE`.

Erreurs :

| Code | Cas |
|---|---|
| 400 | `destinataireId` absent ; demande à soi-même ; destinataire administrateur ; même formation validée |
| 403 | appel par un ADMIN |
| 404 | destinataire inconnu ou compte non actif |
| 409 | une demande `EN_ATTENTE` ou `ACCEPTEE` existe déjà entre les deux, dans un sens ou dans l'autre |

### GET /messagerie/demandes

Paramètres :
- `sens` : `recues` (par défaut) ou `envoyees` ; une autre valeur répond 400 ;
- `page` et `size`.

Ordre : les demandes `EN_ATTENTE` d'abord, puis la plus récente.

Réponse : **200**, une page de demandes au format ci-dessus.

### PATCH /messagerie/demandes/{id}

Corps :

```json
{ "decision": "ACCEPTEE" }
```

`decision` vaut `ACCEPTEE` ou `REFUSEE`.

Réponse : **200**, la demande avec son nouveau statut et `dateReponse`. Si elle est acceptée, le demandeur reçoit une notification `DEMANDE_ACCEPTEE`.

Erreurs :

| Code | Cas |
|---|---|
| 400 | décision absente ou différente de ACCEPTEE et REFUSEE |
| 403 | le demandeur essaie de répondre à sa propre demande ; appel par un ADMIN |
| 404 | demande inconnue, ou qui ne concerne pas l'utilisateur |
| 409 | la demande n'est plus en attente |

---

## 4. Conversations et messages (ADMIN et PARTICIPANT)

**Qui peut écrire à qui ?** Deux personnes peuvent s'écrire si l'une de ces conditions est vraie :
- elles ont validé une même formation ;
- une demande de contact a été acceptée entre elles ;
- l'une des deux est ADMIN.

Sinon, la réponse est **403** « Envoyez d'abord une demande de contact. ». Cette règle est vérifiée à l'ouverture de la conversation **et** à chaque envoi.

**Groupes.**
- Chaque formation a un groupe.
- Ses membres sont les participants actifs qui ont au moins une période VALIDE dans cette formation, plus tous les administrateurs.
- Le groupe est créé une seule fois : au démarrage de l'API pour les formations existantes, et à la création d'une formation.

**Rester à jour sans surcharger le serveur.** Le frontend n'interroge pas tout en permanence : il suit les règles de la section « Interrogations du frontend » ci-dessous (`GET /messagerie/etat` toutes les 30 secondes, nouveaux messages toutes les 5 secondes seulement dans la conversation ouverte, rien quand l'onglet est caché).

### POST /messagerie/conversations/privees

Corps :

```json
{ "utilisateurId": 9 }
```

Réponse :
- **201** si la conversation vient d'être créée, avec l'en-tête `Location: /messagerie/conversations/12` ;
- **200** si elle existait déjà.

Le corps est une conversation, au même format que dans la liste ci-dessous.

Erreurs :

| Code | Cas |
|---|---|
| 400 | avec soi-même ; `utilisateurId` absent |
| 403 | « Envoyez d'abord une demande de contact. » |
| 404 | personne inconnue ou compte non actif |

### GET /messagerie/conversations

Renvoie les conversations privées de l'utilisateur et les groupes dont il est membre. La plus récente d'abord : celle dont le dernier message est le plus récent, ou à défaut celle créée le plus récemment.

Réponse **200** (page) :

```json
{
  "content": [
    {
      "id": 3, "type": "GROUPE", "titre": "Développement web",
      "autre": null, "enLigne": null,
      "formationId": 2, "nombreMembres": 25, "nombreEnLigne": 4,
      "extrait": "Bienvenue à tous !", "dateDernierMessage": "2026-12-24T10:25:00",
      "nonLus": 2, "roleAffiche": null, "libelleRole": null
    },
    {
      "id": 12, "type": "PRIVEE", "titre": "Ben Sawadogo",
      "autre": { "id": 9, "nom": "Sawadogo", "prenom": "Ben" }, "enLigne": true,
      "formationId": null, "nombreMembres": null, "nombreEnLigne": null,
      "extrait": "À demain", "dateDernierMessage": "2026-12-24T09:58:12",
      "nonLus": 0, "roleAffiche": "MODERATEUR", "libelleRole": "Modérateur"
    }
  ],
  "totalElements": 2, "size": 20, "number": 0
}
```

- `extrait` fait au plus 100 caractères. Il vaut « Ce message a été supprimé » si le dernier message a été supprimé, et `null` s'il n'y a encore aucun message.
- `nonLus` compte les messages des autres, non supprimés, envoyés après la dernière lecture de l'utilisateur.
- (lot 14) `roleAffiche` et `libelleRole` : pour une conversation privée, le rôle affiché de l'autre personne (même règle que l'annuaire : `ADMINISTRATEUR`, `FORMATEUR_REFERENT`, `FORMATEUR`, `MODERATEUR`, `INTERVENANT` ou `PARTICIPANT`) ; `null` pour un groupe.

### GET /messagerie/etat

L'état de la messagerie de l'utilisateur connecté, pour les badges. **C'est l'endpoint à interroger toutes les 30 secondes**, avec l'en-tête `If-None-Match`.

Réponse **200**, avec l'en-tête `ETag: "lx3k9a2b-4187"` :

```json
{ "version": "lx3k9a2b-4187", "messagesNonLus": 5, "notificationsNonLues": 2 }
```

- `version` est la valeur de l'ETag, sans les guillemets.
- `messagesNonLus` est le même total que `GET /messagerie/non-lus` (plafonné à 100 par conversation : afficher « 99+ » au-delà de 99).
- `notificationsNonLues` est le même nombre que `GET /notifications/non-lues`.

**Rien de nouveau : 304.** Si le client renvoie la dernière version reçue dans `If-None-Match: "lx3k9a2b-4187"` et que rien n'a changé, la réponse est **304**, sans corps, avec le même `ETag`. Cette réponse est calculée en mémoire, **sans aucune requête à la base**.

La version change dès que quelque chose change pour l'utilisateur :
- un message arrive, est modifié (épinglé) ou supprimé dans une de ses conversations privées ou un de ses groupes ;
- une lecture est enregistrée dans une de ses conversations (ses non-lus, ou les confirmations de lecture des autres) ;
- une notification est créée pour lui, ou lue ;
- une conversation privée est créée avec lui, ou ses formations validées changent (il entre dans un groupe ou en sort).

Quand la version change, le frontend met à jour les badges avec la réponse 200 et, si la liste des conversations est affichée, la recharge (`GET /messagerie/conversations`).

Erreurs : **401** sans jeton, **403** si le compte n'est pas actif (même avec `If-None-Match`).

### GET /messagerie/non-lus

Donne le total des messages non lus, toutes conversations confondues, pour le badge.

Réponse : **200** `{ "nombre": 5 }`.

### GET /messagerie/conversations/{id}/messages

Les messages arrivent toujours du **plus ancien au plus récent**, sous forme de tableau JSON. Paramètres :

| Appel | Résultat |
|---|---|
| sans paramètre | les 30 derniers messages |
| `avant={messageId}` | les 30 messages qui précèdent ce message (historique, quand on remonte) |
| `apres={messageId}` | les nouveaux messages après ce message, 100 au plus (à appeler toutes les 5 secondes avec l'identifiant du dernier message affiché) |

`avant` et `apres` ensemble répondent 400. Un tableau vide signifie qu'il n'y a rien de plus.

**Avec `apres` : ETag et 304.** La réponse porte un en-tête `ETag`. Le client le renvoie au prochain appel avec la **même adresse** (même `apres`) dans `If-None-Match`. S'il n'y a ni nouveau message ni changement dans la conversation, la réponse est **304** sans corps, calculée en mémoire **sans requête à la base**. Dès qu'un nouveau message arrive, la réponse redevient 200 avec les messages et un nouvel `ETag` ; le client avance alors `apres` jusqu'au dernier message reçu. Sans `apres` (30 derniers messages, ou `avant`), il n'y a pas d'ETag.

Réponse **200** :

```json
[
  {
    "id": 101, "conversationId": 12,
    "expediteur": { "id": 9, "nom": "Sawadogo", "prenom": "Ben" },
    "moi": false, "contenu": "Bonjour Awa", "supprime": false, "epingle": false,
    "dateEnvoi": "2026-12-24T09:57:40",
    "statutLecture": null, "luPar": null, "totalMembres": null
  },
  {
    "id": 102, "conversationId": 12,
    "expediteur": { "id": 7, "nom": "Ouédraogo", "prenom": "Awa" },
    "moi": true, "contenu": "Ce message a été supprimé", "supprime": true, "epingle": false,
    "dateEnvoi": "2026-12-24T09:58:12",
    "statutLecture": "LU", "luPar": null, "totalMembres": null
  }
]
```

- Un message supprimé garde sa place, mais `contenu` vaut « Ce message a été supprimé » et `supprime` vaut `true`. Le texte d'origine n'est jamais renvoyé.
- **Confirmations de lecture.** Elles ne sont remplies que pour les messages de l'utilisateur (`moi: true`) :
  - conversation privée : `statutLecture` vaut `ENVOYE` ou `LU` ;
  - groupe : `luPar` (nombre de membres qui l'ont lu) et `totalMembres` (membres actuels du groupe, sans l'expéditeur).
- **Réciprocité, comme sur WhatsApp :**
  - si l'utilisateur connecté a désactivé ses confirmations, il n'en voit aucune (tout vaut `null`) ;
  - une personne qui les a désactivées n'est jamais comptée comme ayant lu.

Erreurs :

| Code | Cas |
|---|---|
| 400 | `avant` et `apres` ensemble |
| 404 | conversation inconnue, ou dont l'utilisateur n'est pas membre |

### POST /messagerie/conversations/{id}/messages

Corps :

```json
{ "contenu": "Bonjour à tous !" }
```

- Le contenu est enregistré sans les espaces autour. Il doit alors faire de 1 à 2000 caractères.
- Réponse : **201**, le message au format ci-dessus.
- Envoyer un message vaut lecture de la conversation jusqu'à ce message : ce qui précède n'est plus compté comme non lu pour l'expéditeur.
- **Conversation privée :** le destinataire a au plus **une** notification `NOUVEAU_MESSAGE` non lue par conversation. Les messages suivants mettent à jour cette notification (expéditeur et date) au lieu d'en créer une nouvelle. Aucune notification si le destinataire a coupé la préférence `messagesPrives`.
- **Groupe :** aucune notification.

Erreurs :

| Code | Cas |
|---|---|
| 400 | `contenu` absent, vide ou de plus de 2000 caractères |
| 403 | conversation privée : « Envoyez d'abord une demande de contact. », ou l'autre personne n'est plus active |
| 404 | conversation inconnue ou inaccessible |

### POST /messagerie/conversations/{id}/lecture

Corps :

```json
{ "dernierMessageId": 102 }
```

- Enregistre que l'utilisateur a lu jusqu'à ce message. La position ne recule jamais : un identifiant plus ancien ne change rien.
- Les notifications de cette conversation passent aussi à lues.

Réponse **200** :

```json
{ "conversationId": 12, "dernierMessageLuId": 102 }
```

Erreur : **404** si la conversation est inaccessible, ou si le message n'appartient pas à cette conversation.

### POST /messagerie/tout-lire (lot 14)

Rôle : tout utilisateur connecté. Sans corps.

- Toutes ses conversations (privées et groupes dont il est membre) sont lues jusqu'à leur dernier message, en une seule requête ; la position ne recule jamais.
- Ses notifications de messagerie (`NOUVEAU_MESSAGE`) passent à lues.
- Le badge (`GET /messagerie/non-lus` et `GET /messagerie/etat`) passe à 0, et la version de `/messagerie/etat` change.

Réponse **200** : le nombre de conversations dont la lecture a avancé (0 si tout était déjà lu).

```json
{ "nombre": 3 }
```

### GET /messagerie/conversations/{id}/epingles

Rôle : tout membre de la conversation.

- Renvoie les messages épinglés et non supprimés, du plus ancien au plus récent.
- Réponse : **200**, un tableau de messages.
- Erreur : **404** si la conversation est inaccessible.

### GET /messagerie/parametres

Réponse **200** :

```json
{ "confirmationLecture": true }
```

### PATCH /messagerie/parametres

Corps :

```json
{ "confirmationLecture": false }
```

- Réponse : **200**, les réglages à jour.
- Erreur : **400** si `confirmationLecture` est absent.

### PATCH /messagerie/messages/{id}/epingle (ADMIN)

Corps :

```json
{ "epingle": true }
```

`true` épingle le message, `false` le détache.

Réponse : **200**, le message.

Erreurs :

| Code | Cas |
|---|---|
| 400 | message d'une conversation privée (seuls les messages de groupe s'épinglent) ; `epingle` absent |
| 403 | appel par un participant |
| 404 | message inconnu |
| 409 | message supprimé |

### DELETE /messagerie/messages/{id} (ADMIN)

- Marque le message supprimé : il est détaché s'il était épinglé, et le serveur enregistre qui l'a supprimé et quand.
- Réponse : **204**.

Erreurs :

| Code | Cas |
|---|---|
| 403 | appel par un participant |
| 404 | message inconnu, ou conversation privée dont l'administrateur ne fait pas partie |

---

## Interrogations du frontend

Pour 1 000 utilisateurs connectés, ce sont les interrogations répétées qui coûtent le plus cher au serveur. Le frontend suit donc ces règles :

| Quoi | Quand | Comment |
|---|---|---|
| `GET /messagerie/etat` | toutes les **30 secondes** | avec `If-None-Match` = dernier `ETag` reçu ; 304 = rien à faire |
| `GET /messagerie/conversations/{id}/messages?apres={dernierId}` | toutes les **5 secondes**, **seulement pour la conversation ouverte à l'écran** | avec `If-None-Match` = dernier `ETag` reçu pour cette adresse ; 304 = rien à faire |
| `GET /messagerie/conversations` | quand `/messagerie/etat` renvoie une nouvelle version, et à l'ouverture de la page | sans ETag |
| tout le reste | sur une action de l'utilisateur | |

- **Onglet caché : plus aucune interrogation.** Le frontend surveille `document.visibilityState` (événement `visibilitychange`). Quand il vaut `hidden`, il arrête ses minuteries ; quand l'onglet redevient `visible`, il appelle tout de suite `/messagerie/etat` (et les nouveaux messages de la conversation ouverte), puis reprend le rythme normal.
- **Le 304 avec Angular.** Le `HttpClient` d'Angular traite une réponse 304 comme une erreur (`HttpErrorResponse` avec `status === 304`) : le frontend doit l'intercepter et la considérer comme « rien de nouveau ». Le navigateur ne le fait pas tout seul : les réponses de l'API portent `Cache-Control: no-store`, c'est donc le frontend qui garde le dernier `ETag` et l'envoie lui-même dans `If-None-Match`.
- **L'en-tête `ETag` est lisible par le frontend**, y compris en développement depuis `http://localhost:4200` (il est déclaré dans `Access-Control-Expose-Headers`).
- Le statut « en ligne » des personnes (`enLigne`) ne change pas la version : il est mis à jour quand la liste des conversations ou l'annuaire sont rechargés.

**Limite connue.** Les versions sont gardées **en mémoire, dans une instance de l'API**. Avec une seule instance (le déploiement prévu), tout fonctionne. Avec plusieurs instances derrière un répartiteur de charge, chacune aurait ses propres versions : un client passant d'une instance à l'autre recevrait des réponses 200 inutiles, et une instance ne verrait pas les changements faits par une autre. Il faudrait alors un stockage partagé des versions (par exemple Redis). Après un redémarrage de l'API, les anciennes versions ne sont jamais reconnues : chaque client reçoit une réponse 200 complète à sa première interrogation.

## 5. Partage de position

Sans partage actif, l'utilisateur est en **mode fantôme** : personne ne voit sa position. C'est l'état par défaut. Seule la dernière position est gardée, et elle est effacée à l'arrêt du partage : il n'y a aucun historique.

### PUT /positions/moi

Active ou modifie le partage. Corps :

```json
{
  "visibilite": "CHOISIS",
  "destinataires": [9, 14],
  "duree": "HUIT_HEURES",
  "confirmeTous": false
}
```

| Champ | Valeurs |
|---|---|
| `visibilite` | `CONTACTS` : les personnes avec qui on a une conversation privée ; `CHOISIS` : les destinataires listés ; `TOUS` : tout utilisateur connecté |
| `destinataires` | obligatoire, et seulement, pour `CHOISIS` : des membres actifs autres que soi |
| `duree` | `UNE_HEURE`, `HUIT_HEURES` ou `ILLIMITEE` |
| `confirmeTous` | obligatoire à `true` pour `TOUS` (absent = `false`) |

`dateFin` vaut maintenant + la durée, ou `null` pour `ILLIMITEE`.

Réponse **200** :

```json
{
  "actif": true, "visibilite": "CHOISIS",
  "destinataires": [ { "id": 9, "nom": "Sawadogo", "prenom": "Ben" }, { "id": 14, "nom": "Kaboré", "prenom": "Kadi" } ],
  "dateDebut": "2026-12-24T10:30:00", "dateFin": "2026-12-24T18:30:00",
  "latitude": null, "longitude": null, "precisionMetres": null, "datePosition": null
}
```

Erreurs :

| Code | Cas |
|---|---|
| 400 | `visibilite` ou `duree` absente ; `CHOISIS` sans destinataire ; destinataires avec une autre visibilité ; soi-même parmi les destinataires ; `TOUS` sans `confirmeTous: true` |
| 404 | un destinataire inconnu ou non actif |

Avec `TOUS` sans confirmation, le message est : « Attention : avec TOUS, chaque membre connecté verra votre position. Confirmez en envoyant confirmeTous=true. ». Le frontend peut l'afficher dans une boîte de confirmation, puis renvoyer la requête avec `confirmeTous: true`.

### POST /positions/moi/coordonnees

Met à jour la dernière position. Corps :

```json
{ "latitude": 12.3714, "longitude": -1.5197, "precisionMetres": 20 }
```

- `latitude` : de -90 à 90. `longitude` : de -180 à 180. `precisionMetres` : facultatif, 0 ou plus.
- Réponse : **200**, le partage avec la nouvelle position.

Erreurs :

| Code | Cas |
|---|---|
| 400 | coordonnées absentes ou hors limites |
| 409 | aucun partage actif (mode fantôme ou partage expiré) |

### GET /positions/moi

Réponse : **200**, mon partage au format ci-dessus, ou le mode fantôme :

```json
{
  "actif": false, "visibilite": null, "destinataires": [],
  "dateDebut": null, "dateFin": null,
  "latitude": null, "longitude": null, "precisionMetres": null, "datePosition": null
}
```

### DELETE /positions/moi

- Arrête le partage et efface la position.
- Réponse : **204**, même s'il n'y avait aucun partage.

### GET /positions

Renvoie les positions que l'utilisateur connecté a le droit de voir, triées par nom puis prénom. Une position n'est renvoyée que si le partage n'a pas expiré, si une position a déjà été envoyée et si le compte du partageur est actif.

- L'ADMIN n'a aucun droit particulier.
- Sa propre position n'est pas dans la liste.

Réponse **200** (page) :

```json
{
  "content": [
    { "id": 9, "nom": "Sawadogo", "prenom": "Ben", "latitude": 12.3714, "longitude": -1.5197,
      "precisionMetres": 20, "datePosition": "2026-12-24T10:31:05" }
  ],
  "totalElements": 1, "size": 20, "number": 0
}
```

Une tâche planifiée supprime les partages expirés toutes les 5 minutes. En attendant, un partage expiré est déjà invisible et traité comme le mode fantôme.

---

## 6. Signalements

### POST /signalements

Rôle : tout utilisateur connecté. Corps, avec **exactement une** cible, un motif choisi dans la liste
(`categorie`) et un texte facultatif (`details`) :

```json
{ "messageId": 102, "categorie": "PROPOS_DEPLACES", "details": "Insultes répétées" }
```

ou

```json
{ "membreId": 9, "categorie": "FAUX_PROFIL" }
```

| `categorie` | Libellé à afficher | Grave |
|---|---|---|
| `PROPOS_DEPLACES` | Propos déplacés | non |
| `HARCELEMENT` | Harcèlement | **oui** |
| `FAUX_PROFIL` | Faux profil | non |
| `SPAM` | Spam ou publicité | non |
| `CONTENU_ILLEGAL` | Contenu illégal ou dangereux | **oui** |
| `AUTRE` | Autre (texte obligatoire) | non |

- `details` est enregistré sans les espaces autour, 500 caractères au plus ; il est **obligatoire** pour `AUTRE`.
- Le champ `motif` de la réponse garde le texte saisi, ou le libellé de la catégorie s'il n'y a pas de texte.
- **Ancienne forme, toujours acceptée** : `{ "membreId": 9, "motif": "Faux profil" }` (sans `categorie`).
  Le texte est obligatoire (1 à 500 caractères) et la catégorie vaut `AUTRE`. Les signalements faits avant
  le lot 10 ont aussi la catégorie `AUTRE`.
- Réponse : **201**, avec l'en-tête `Location: /signalements/8`.

```json
{
  "id": 8,
  "auteur": { "id": 7, "nom": "Ouédraogo", "prenom": "Awa" },
  "cible": "MESSAGE",
  "messageId": 102, "conversationId": 12, "extraitMessage": "Texte du message signalé",
  "auteurMessage": { "id": 9, "nom": "Sawadogo", "prenom": "Ben" },
  "membre": null,
  "motif": "Insultes répétées",
  "statut": "OUVERT",
  "dateSignalement": "2026-12-24T10:40:00",
  "traitePar": null, "dateTraitement": null,
  "categorie": "PROPOS_DEPLACES", "libelleCategorie": "Propos déplacés",
  "prioritaire": false
}
```

**Signalement prioritaire** (calculé à chaque lecture) : un signalement `OUVERT` est prioritaire si sa
catégorie est grave (`HARCELEMENT`, `CONTENU_ILLEGAL`), **ou** si sa cible (le même message ou le même membre)
a au moins **3 signalements ouverts d'auteurs différents**. Un signalement traité n'est jamais prioritaire.

Erreurs :

| Code | Cas |
|---|---|
| 400 | aucune cible ou deux cibles ; catégorie inconnue ; texte trop long ; `AUTRE` ou ancienne forme sans texte ; se signaler soi-même ou son propre message |
| 404 | message inconnu ou que l'auteur ne voit pas ; membre inconnu ou non actif |
| 409 | l'auteur a déjà un signalement `OUVERT` sur la même cible |

### GET /signalements (ADMIN)

Paramètres :
- `statut` : `OUVERT` ou `TRAITE` (facultatif ; sans lui, tous) ;
- `page` et `size`.

Ordre : les signalements **prioritaires** d'abord, puis les autres ouverts, du plus ancien au plus récent,
puis les traités.

Réponse : **200**, une page de signalements au format ci-dessus. Pour une cible membre, `membre` est rempli et les champs du message valent `null`.

Erreur : **403** pour un participant.

### PATCH /signalements/{id} (ADMIN)

Corps facultatif :

```json
{ "supprimerMessage": true }
```

- Passe le signalement à `TRAITE` et remplit `traitePar` et `dateTraitement`.
- Avec `supprimerMessage: true`, le message signalé est aussi marqué supprimé.
- Réponse : **200**, le signalement à jour. Si le message a été supprimé, `extraitMessage` vaut « Ce message a été supprimé ».

Erreurs :

| Code | Cas |
|---|---|
| 400 | `supprimerMessage: true` sur un signalement de membre |
| 403 | appel par un participant |
| 404 | signalement inconnu |
| 409 | signalement déjà traité |
