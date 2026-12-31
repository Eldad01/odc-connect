# API des événements

Ce document décrit les adresses `/evenements` pour le frontend :
- écrans D10, D17, M11 et M16 ;
- encadré « Prochain événement » de D01 et M01.

Toutes les erreurs suivent le format commun : `{ "date", "code", "message", "champs" }`.

## Règles communes

| Adresses | Qui |
|---|---|
| `GET /evenements`, `GET /evenements/a-venir`, `GET /evenements/{id}`, `POST` et `DELETE /evenements/{id}/inscription` | tout utilisateur connecté (compte actif) |
| `POST /evenements`, `PUT` et `DELETE /evenements/{id}` | ADMIN seulement (403 sinon) |

**Qui voit quel événement :**
- un événement sans groupe (`groupe: null`) est visible par toute la communauté ;
- un événement de groupe n'est visible que par les membres de ce groupe ;
- l'administrateur voit tout.

Un événement qu'on ne peut pas voir répond **404**, comme s'il n'existait pas.

**Lien Visio :** il n'est renvoyé (`lienVisio`) qu'aux inscrits et à l'administrateur. Pour les autres, il vaut `null`,
et `lienVisioDisponibleApresInscription: true` permet d'afficher « le lien arrive après inscription ». Ce champ vaut
`true` seulement pour un événement **en ligne** que l'utilisateur n'a pas encore rejoint, et `false` en présentiel.

**Champs pour le bouton « Je m'inscris » :**

| Champ | Sens |
|---|---|
| `inscrit` | je suis inscrit |
| `enCours` | l'événement a commencé et n'est pas fini |
| `complet` | plus aucune place |
| `inscriptionOuverte` | `false` si l'événement a commencé ou est complet : afficher « Je m'inscris » seulement si `true` et `inscrit` est faux |
| `placesRestantes` | `null` si les places sont illimitées |

## Un événement dans une liste

```json
{
  "id": 7,
  "titre": "Atelier Angular : les signaux",
  "type": "ATELIER",
  "format": "EN_LIGNE",
  "debut": "2027-01-12T14:00:00",
  "fin": "2027-01-12T17:00:00",
  "lieu": null,
  "groupe": { "id": 4, "intitule": "Full Stack 2026" },
  "nombreInscrits": 12,
  "placesRestantes": 18,
  "complet": false,
  "enCours": false,
  "inscriptionOuverte": true,
  "inscrit": false,
  "organisateur": { "id": 3, "nom": "Kaboré", "prenom": "Paul", "role": "PARTICIPANT", "roleGroupe": "FORMATEUR_REFERENT" }
}
```

`type` : `ATELIER`, `WEBINAIRE`, `RENCONTRE` ou `ALUMNI`. `format` : `EN_LIGNE` ou `PRESENTIEL`.
`organisateur` (lot 14) : comme dans le détail, sans e-mail ; `roleGroupe` est son rôle dans le groupe de
l'événement, ou `null` (événement de toute la communauté, ou organisateur qui n'est pas membre du groupe).
`groupe` vaut `null` pour un événement de toute la communauté.

## GET /evenements (vue calendrier)

Renvoie les événements qui touchent un mois, triés par date de début. Un événement à cheval sur deux mois apparaît dans les deux. La réponse est une liste, sans pagination.

| Paramètre | Effet |
|---|---|
| `mois` | `AAAA-MM`, ex. `2027-01` ; mois en cours par défaut ; un autre format répond 400 |
| `groupe` | identifiant d'un de mes groupes (404 si je n'en suis pas membre) |

## GET /evenements/a-venir

Renvoie les prochains événements pas encore finis, le plus proche d'abord : écran « À venir » et encadré « Prochain événement » (`limite=1`). Un événement en cours y reste jusqu'à sa fin (`enCours: true`).

| Paramètre | Effet |
|---|---|
| `limite` | 3 par défaut, de 1 à 20 (400 sinon) |
| `groupe` | comme ci-dessus |

## GET /evenements/{id}

Renvoie l'événement de la liste, avec en plus la description, les places, le lien Visio, l'organisateur, le déroulé et la date de création.

```json
{
  "id": 7,
  "titre": "Atelier Angular : les signaux",
  "description": "Prise en main des signaux et de la détection des changements.",
  "type": "ATELIER",
  "format": "EN_LIGNE",
  "debut": "2027-01-12T14:00:00",
  "fin": "2027-01-12T17:00:00",
  "lieu": null,
  "groupe": { "id": 4, "intitule": "Full Stack 2026" },
  "places": 30,
  "nombreInscrits": 12,
  "placesRestantes": 18,
  "complet": false,
  "enCours": false,
  "inscriptionOuverte": true,
  "inscrit": false,
  "lienVisio": null,
  "lienVisioDisponibleApresInscription": true,
  "organisateur": { "id": 1, "nom": "Kaboré", "prenom": "Paul", "role": "ADMIN", "roleGroupe": "FORMATEUR_REFERENT" },
  "deroule": [
    { "heure": "14:00", "titre": "Accueil", "texte": "Présentation de l'atelier" },
    { "heure": "14:30", "titre": "Atelier pratique", "texte": null }
  ],
  "dateCreation": "2026-12-30T09:00:00"
}
```

`organisateur.roleGroupe` donne le rôle de l'organisateur dans le groupe de l'événement s'il en est membre (`null` sinon). L'adresse e-mail de l'organisateur n'est jamais renvoyée.

## POST /evenements/{id}/inscription

Inscription immédiate : c'est le bouton « Je m'inscris ». La réponse est le détail de l'événement, lien Visio compris.

| Code | Cas |
|---|---|
| **201** | inscription faite |
| **200** | j'étais déjà inscrit (pas de doublon) |
| **404** | événement introuvable ou que je ne peux pas voir |
| **409** | « L'événement est complet. » ou « L'événement a déjà commencé : les inscriptions sont fermées. » |

## DELETE /evenements/{id}/inscription

| Code | Cas |
|---|---|
| **204** | désinscription faite (ou je n'étais pas inscrit) |
| **409** | l'événement a déjà commencé |

## POST /evenements et PUT /evenements/{id} (ADMIN)

```json
{
  "titre": "Atelier Angular : les signaux",
  "description": "Prise en main des signaux.",
  "type": "ATELIER",
  "debut": "2027-01-12T14:00:00",
  "fin": "2027-01-12T17:00:00",
  "format": "EN_LIGNE",
  "lieu": null,
  "lienVisio": "https://visio.exemple.com/atelier-angular",
  "places": 30,
  "groupeId": 4,
  "deroule": [ { "heure": "14:00", "titre": "Accueil", "texte": "Présentation" } ]
}
```

- `places` vide (`null`) : places illimitées ; sinon 1 au minimum.
- `groupeId` vide : événement de toute la communauté.
- `deroule` : 30 étapes au plus. `heure` est facultative, au format `HH:mm`.
- L'organisateur est l'administrateur qui crée l'événement.
- `PUT` remplace tout l'événement.

| Code | Cas |
|---|---|
| **201** / **200** | événement créé / modifié |
| **400** | champ invalide, fin pas après le début, lieu manquant en présentiel, lien Visio manquant en ligne ou pas en https, `places` < 1 |
| **403** | l'utilisateur n'est pas ADMIN |
| **404** | groupe introuvable |
| **409** | (`PUT`) `places` inférieur au nombre d'inscrits |

## DELETE /evenements/{id} (ADMIN)

**204** : l'événement et ses inscriptions sont supprimés. **404** s'il n'existe pas.

Un groupe qui a des événements ne peut pas être supprimé : `DELETE /groupes/{id}` répond **409**,
« Impossible de supprimer ce groupe : des événements y sont rattachés. ».

## Notifications (plus tard)

Ce lot n'envoie ni e-mail ni notification. Le backend publie déjà trois événements internes, que le lot des notifications écoutera :

| Événement interne | Quand | Usage prévu |
|---|---|---|
| `InscriptionEvenementConfirmee(evenementId, utilisateurId)` | après une inscription | envoyer le lien Visio à l'inscrit |
| `EvenementModifie(evenementId)` | après une modification | prévenir les inscrits (nouvel horaire, nouveau lien) |
| `EvenementSupprime(evenementId, titre, inscritsIds)` | après une suppression | prévenir les inscrits de l'annulation |
