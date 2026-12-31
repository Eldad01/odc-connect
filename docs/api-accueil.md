# API de l'accueil

Ce document décrit les routes du lot 11 (migration V17) pour l'écran d'accueil (D01, M01) : la checklist
« Bienvenue Awa ! Commencez ici » et l'encadré « En ligne maintenant ». L'annuaire du lot 11 (catégories,
compteurs, tri par activité, rôle affiché, promotions) est décrit dans [api-messagerie.md](api-messagerie.md),
section 2.

Toutes ces routes sont ouvertes à **tout utilisateur connecté**, administrateurs compris : c'est le frontend qui
choisit d'afficher la checklist. Sans jeton : 401. Aucune réponse ne contient d'adresse e-mail ni de date
d'activité.

| Route | Rôle |
|---|---|
| `GET /accueil/checklist` | tout utilisateur connecté |
| `PUT /accueil/carte-visitee` | tout utilisateur connecté |
| `GET /communaute/presence` | tout utilisateur connecté |

## 1. Checklist d'accueil

### GET /accueil/checklist

Les 4 étapes, toujours dans cet ordre, calculées en une requête :

| `code` | `libelle` | Terminée quand… |
|---|---|---|
| `PROFIL` | Compléter mon profil | la bio, la ville **et** le pays sont renseignés (`PATCH /moi/profil`) ; le téléphone n'est pas exigé |
| `PRESENTATION` | Me présenter à la communauté | j'ai au moins une publication, dans n'importe quelle catégorie |
| `CARTE` | Explorer la carte des membres | j'ai ouvert la carte (`PUT /accueil/carte-visitee`) |
| `EVENEMENT` | Participer à un événement | je suis inscrit à au moins un événement (une désinscription la retire) |

```json
{
  "etapes": [
    { "code": "PROFIL", "libelle": "Compléter mon profil", "terminee": true },
    { "code": "PRESENTATION", "libelle": "Me présenter à la communauté", "terminee": true },
    { "code": "CARTE", "libelle": "Explorer la carte des membres", "terminee": false },
    { "code": "EVENEMENT", "libelle": "Participer à un événement", "terminee": false }
  ],
  "nombreTerminees": 2,
  "total": 4,
  "prochaineEtape": { "code": "CARTE", "libelle": "Explorer la carte des membres", "terminee": false }
}
```

`prochaineEtape` est la première étape non terminée dans l'ordre (« Prochaine étape : Explorer la carte » sur
M01). Elle vaut `null` quand les 4 étapes sont faites.

### PUT /accueil/carte-visitee

Sans corps. Le frontend l'appelle en ouvrant la carte des membres. La date de la première visite est notée
(colonne `carte_visitee_le`, V17) ; les appels suivants ne changent rien. Réponse : **204**.
`GET /positions` ne change pas.

## 2. En ligne maintenant

### GET /communaute/presence

Mêmes règles que l'annuaire : seuls les comptes `ACTIF` comptent, et « en ligne » veut dire actif depuis moins
de 2 minutes.

```json
{
  "nombreEnLigne": 12,
  "nombreActifs": 328,
  "enLigne": [
    { "id": 9, "nom": "Sawadogo", "prenom": "Moussa" },
    { "id": 14, "nom": "Zongo", "prenom": "Fatimata" }
  ]
}
```

- `nombreEnLigne` compte l'utilisateur connecté s'il est en ligne.
- `enLigne` : 5 membres en ligne au plus, pour les avatars, **sans** l'utilisateur connecté. Ordre stable : le
  plus récemment actif d'abord, puis nom, prénom et id.
- Le code n'a pas de réglage pour masquer son statut en ligne : il sera décidé au lot 12.
