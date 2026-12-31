# API des liens d'invitation

Ce document décrit les adresses `/invitations` pour le frontend (écrans D13, D14, M13 et D20).

C'est un **second chemin d'inscription**. L'invitation par e-mail (US 01 : l'admin inscrit la personne, qui reçoit un
lien d'activation valable 72 h) ne change pas.

Toutes les erreurs suivent le format commun : `{ "date", "code", "message", "champs" }`.

## Qui peut faire quoi

| Adresses | Qui |
|---|---|
| `POST /invitations/liens`, `GET /invitations/liens`, `POST /invitations/liens/{id}/revocation` | ADMIN seulement (403 sinon) |
| `POST /invitations/verification`, `POST /invitations/inscription` | public, sans connexion |
| `POST /invitations/rejoindre` | tout utilisateur connecté |

## Le parcours complet

1. **L'admin crée un lien** (D14) : `POST /invitations/liens`. La réponse contient l'adresse complète
   `https://<frontend>/inscription#jeton=<jeton>`. **Elle n'est donnée qu'une seule fois** : le serveur ne garde
   que l'empreinte du jeton, il ne peut plus la retrouver. L'admin la copie et l'envoie (WhatsApp, e-mail…).
2. **La personne ouvre le lien.** Le jeton est après `#` : le navigateur ne l'envoie jamais au serveur, et il
   n'apparaît pas dans les journaux de nginx. La page `/inscription` le lit dans `location.hash`, puis l'efface de
   la barre d'adresse (`history.replaceState`).
3. **La page vérifie le lien** : `POST /invitations/verification { jeton }`. Elle affiche le groupe, la formation,
   le statut de formation, l'e-mail imposé s'il y en a un, et « expire dans 23 h 12 min ».
   Si le lien n'est plus valable, elle affiche le message reçu (410) au lieu du formulaire.
4. **La personne remplit le formulaire** (D13 / M13) : `POST /invitations/inscription`.
5. **Le compte est créé et connecté** : même réponse que `POST /auth/connexion`, avec une session courte
   (lot 14) : comme une connexion avec « Se souvenir de moi » décoché (voir `docs/api-authentification.md`).
   Le frontend range le jeton d'accès et va à l'accueil.

Une personne **qui a déjà un compte** se connecte, puis rejoint le groupe : `POST /invitations/rejoindre { jeton }`.

**Le jeton n'est jamais dans une adresse d'API** : il voyage toujours dans le corps d'une requête POST.

## Ce que crée une inscription

- un compte **PARTICIPANT ACTIF**, avec la date d'acceptation de la charte et le lien d'origine ;
- l'adhésion au groupe du lien, avec le rôle **MEMBRE** ;
- dans la formation du groupe, un parcours et une période **déjà validée**, avec le statut choisi par l'admin dans
  le lien (`EN_COURS`, `TERMINEE` ou `ABANDONNEE`). La personne apparaît donc tout de suite dans « formations
  validées » de l'annuaire, reçoit les offres de sa formation et rejoint le groupe de messagerie ;
- une utilisation de plus sur le lien.

`POST /invitations/rejoindre` fait les trois derniers points. Si la personne a déjà un parcours dans cette
formation, rien n'est ajouté à son parcours.

## Créer un lien (ADMIN)

`POST /invitations/liens`

```json
{
  "groupeId": 3,
  "statutFormation": "TERMINEE",
  "type": "CAMPAGNE",
  "dureeJours": 7,
  "utilisationsMax": 40,
  "emailInvite": null
}
```

| Champ | Règle |
|---|---|
| `groupeId` | obligatoire, groupe existant (404 sinon) |
| `statutFormation` | obligatoire : `EN_COURS`, `TERMINEE` ou `ABANDONNEE` |
| `type` | obligatoire : `INDIVIDUEL`, `CAMPAGNE` ou `RECRUTEMENT` (simple étiquette) |
| `dureeJours` | obligatoire, de 1 à 30 |
| `utilisationsMax` | facultatif, au moins 1 ; vide = sans limite. Pour `INDIVIDUEL`, vaut **1 par défaut** si rien n'est envoyé, mais l'admin peut mettre une autre valeur |
| `emailInvite` | facultatif : seule cette adresse pourra s'inscrire ou rejoindre avec ce lien |

Réponse **201** :

```json
{
  "url": "https://connect.odc.example/inscription#jeton=q3Y0b8Jx…Ka3f",
  "lien": {
    "id": 12,
    "suffixe": "a3f",
    "groupe": { "id": 3, "intitule": "Full Stack 2026" },
    "formation": { "id": 1, "intitule": "Développement web" },
    "statutFormation": "TERMINEE",
    "type": "CAMPAGNE",
    "utilisations": 0,
    "utilisationsMax": 40,
    "dateExpiration": "2027-01-17T10:00:00",
    "etat": "ACTIF",
    "emailInvite": null,
    "creePar": { "id": 1, "nom": "ODC", "prenom": "Admin" },
    "dateCreation": "2027-01-10T10:00:00",
    "revoqueLe": null
  }
}
```

Le jeton fait 256 bits (43 caractères). Seuls ses 3 derniers caractères (`suffixe`) sont gardés, pour afficher
« •••• •a3f » dans la liste.

## Lister les liens (ADMIN)

`GET /invitations/liens?etat=ACTIF&page=0&size=20` : les plus récents d'abord. `etat` est facultatif.

Chaque élément a la forme de `lien` ci-dessus (jamais l'adresse complète). L'écran affiche « utilisé 3 / 10 » avec
`utilisations` et `utilisationsMax` (`null` = sans limite).

| `etat` | Sens |
|---|---|
| `ACTIF` | utilisable |
| `EXPIRE` | date d'expiration passée |
| `REVOQUE` | révoqué par un admin |
| `EPUISE` | nombre d'utilisations atteint |

Si plusieurs états s'appliquent, l'ordre est : `REVOQUE`, puis `EXPIRE`, puis `EPUISE`.

## Révoquer un lien (ADMIN)

`POST /invitations/liens/{id}/revocation` : **200** avec le lien (`etat: "REVOQUE"`). Révoquer deux fois ne change
rien. 404 si le lien n'existe pas.

## Vérifier un lien (public)

`POST /invitations/verification`

```json
{ "jeton": "q3Y0b8Jx…Ka3f" }
```

Réponse **200** :

```json
{
  "groupe": { "id": 3, "intitule": "Full Stack 2026" },
  "formation": { "id": 1, "intitule": "Développement web" },
  "statutFormation": "TERMINEE",
  "emailImpose": null,
  "expireLe": "2027-01-17T10:00:00",
  "secondesRestantes": 83520
}
```

Pour « expire dans 23 h 12 min », le frontend calcule à partir de `secondesRestantes`. Si `emailImpose` n'est pas
`null`, il préremplit le champ e-mail et le bloque.

| Code | Cas | Message |
|---|---|---|
| 404 | jeton inconnu | « Lien d'invitation introuvable. » |
| 410 | lien expiré | « Ce lien d'invitation a expiré. » |
| 410 | lien révoqué | « Ce lien d'invitation a été révoqué. » |
| 410 | lien épuisé | « Ce lien d'invitation a déjà servi le nombre de fois prévu. » |
| 429 | trop de requêtes | voir « Limite par adresse IP » |

## S'inscrire (public)

`POST /invitations/inscription`

```json
{
  "jeton": "q3Y0b8Jx…Ka3f",
  "prenom": "Awa",
  "nom": "Traoré",
  "email": "awa.traore@exemple.com",
  "telephone": "+226 70 12 34 56",
  "motDePasse": "un mot de passe",
  "charteAcceptee": true
}
```

| Champ | Règle |
|---|---|
| `prenom`, `nom` | obligatoires, 100 caractères au plus |
| `email` | obligatoire, format e-mail ; s'il existe déjà : **409** « Un compte existe déjà avec cette adresse : connectez-vous. » |
| `telephone` | **obligatoire ici**. Mêmes règles que le profil : chiffres, « + » facultatif au début, 8 à 15 chiffres, espaces retirés. Déjà utilisé : **409** « Ce numéro de téléphone est déjà utilisé. » (sans dire par qui) |
| `motDePasse` | 8 caractères au moins |
| `charteAcceptee` | doit valoir `true`, sinon **400** « Vous devez accepter la charte de la communauté. » |

Si le lien impose une adresse et que `email` est différent : **400** « Ce lien d'invitation est réservé à une autre
adresse e-mail. »

Réponse **201** : la même que `POST /auth/connexion`, avec le cookie `jeton_renouvellement`. Depuis le lot 14,
c'est un cookie de session (sans `Max-Age`) et la session dure 12 heures au plus, comme une connexion avec
`seSouvenirDeMoi: false` :

```json
{
  "jetonAcces": "eyJhbGciOi…",
  "typeJeton": "Bearer",
  "expireDans": 900,
  "role": "PARTICIPANT",
  "prenom": "Awa",
  "nom": "Traoré"
}
```

Autres erreurs : 404 et 410 comme pour la vérification, 429 (limite par adresse IP), 503 avec `Retry-After` quand
trop de mots de passe sont calculés en même temps (comme pour la connexion).

**Nombre d'utilisations sûr :** la dernière place d'un lien est contrôlée sur le lien verrouillé en base. Deux
inscriptions en même temps ne dépassent jamais `utilisationsMax` : la seconde reçoit 410.

## Rejoindre un groupe (connecté)

`POST /invitations/rejoindre`

```json
{ "jeton": "q3Y0b8Jx…Ka3f" }
```

Réponse **200** :

```json
{ "groupe": { "id": 3, "intitule": "Full Stack 2026" }, "dejaMembre": false }
```

- déjà membre : **200** avec `dejaMembre: true`, sans doublon et sans compter une utilisation ;
- lien réservé à une autre adresse : **403** ;
- lien inconnu : 404 ; expiré, révoqué ou épuisé : 410 ;
- sans connexion : 401.

## Limite par adresse IP

`POST /invitations/verification` et `POST /invitations/inscription` acceptent **20 requêtes par minute et par
adresse IP**. Au-delà, la réponse est **429** avec l'en-tête `Retry-After` (secondes à attendre) :

```
HTTP/1.1 429 Too Many Requests
Retry-After: 37
```

```json
{
  "date": "2027-01-10T10:00:23Z",
  "code": 429,
  "message": "Trop de tentatives depuis votre adresse : réessayez dans une minute."
}
```

Le frontend affiche le message et réactive le bouton après `Retry-After` secondes.

**Quelle adresse compte :**
- derrière notre nginx, l'en-tête `X-Real-IP` (posé par nginx avec `$remote_addr`) ;
- il n'est lu que si la requête vient du réseau Docker de nginx (propriété `app.securite.proxys-de-confiance`,
  variable `PROXYS_DE_CONFIANCE`, par défaut `172.16.0.0/12`). Sinon, c'est l'adresse de connexion ;
- un `X-Real-IP` envoyé par le visiteur lui-même est donc ignoré, et la première valeur de `X-Forwarded-For`,
  qu'il peut inventer, n'est jamais utilisée.

**Mémoire bornée :** le compteur garde 10 000 adresses au plus. Quand il est plein, les fenêtres de plus d'une
minute sont effacées ; s'il reste plein d'adresses récentes, une nouvelle adresse reçoit 429 plutôt que de passer
sans limite.

**Limite connue :** le compteur est propre à une instance de l'API. Avec plusieurs instances, il faudrait un
stockage partagé (par exemple Redis).

La limite se règle avec `app.invitations.requetes-par-minute` (20 par défaut). `POST /auth/connexion` n'est pas
concerné : il garde ses protections (blocage du compte après 5 échecs en 15 minutes, et 503 quand trop de mots de
passe sont calculés en même temps).

## Confidentialité

- le jeton en clair n'est jamais enregistré ni écrit dans les journaux : la base ne garde que son empreinte
  SHA-256 et ses 3 derniers caractères ;
- les journaux ne contiennent que l'identifiant du lien et du compte, jamais l'e-mail ni le téléphone ;
- supprimer un groupe supprime ses liens d'invitation.
