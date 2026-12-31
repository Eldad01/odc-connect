# API des offres (opportunités)

Ce document décrit les adresses `/offres` pour le frontend (écrans D11, D18, M12 et M17 du prototype).
Toutes les erreurs suivent le format commun : `{ "date", "code", "message", "champs" }`.

## Règles communes

| Adresses | Qui |
|---|---|
| `GET /offres`, `GET /offres/{id}`, `GET /offres/{id}/pdf` | tout utilisateur connecté |
| `POST`, `PUT`, `PATCH`, `DELETE /offres…`, `POST` et `DELETE /offres/{id}/pdf` | ADMIN seulement (403 sinon) |

**Moyen de candidater.** La plateforme ne reçoit pas les candidatures : chaque offre indique au moins un moyen de
candidater, parmi un **PDF**, un **lien** (`lienSite`, en https) et un **e-mail** (`emailContact`).
- À la création, il en faut au moins un (400 sinon). Le PDF peut être envoyé avec l'offre (multipart).
- Ensuite, le dernier moyen ne peut pas être retiré :
  - un `PATCH` qui vide le lien et l'e-mail d'une offre sans PDF répond **400** ;
  - supprimer le PDF d'une offre sans lien ni e-mail répond **409**.

**Ancien champ `contactCandidature`.**
- En entrée, il reste accepté : il est rangé dans `emailContact` s'il contient « @ », sinon dans `lienSite`, qui doit alors être en https.
- En sortie, il vaut `emailContact` s'il existe, sinon `lienSite`. Les nouveaux écrans utilisent `lienSite` et `emailContact`.

## L'offre renvoyée

`GET /offres/{id}`, et la réponse de `POST`, `PUT`, `PATCH` et `PATCH …/cloture` :

```json
{
  "id": 12,
  "titre": "Développeur Angular",
  "organisation": "Orange",
  "typeContrat": "EMPLOI",
  "description": "Rejoindre l'équipe web…",
  "competencesRequises": "Angular, TypeScript",
  "contactCandidature": "rh@exemple.com",
  "datePublication": "2026-12-30T09:00:00",
  "dateLimite": "2027-01-31T23:59:00",
  "statut": "ACTIVE",
  "formationsIds": [2],
  "lieu": "Dakar",
  "duree": "6 mois",
  "contrat": "CDI",
  "missions": ["Développer les écrans", "Écrire les tests"],
  "lienSite": "https://exemple.com/postuler",
  "emailContact": "rh@exemple.com",
  "pdfDisponible": true,
  "dateCloture": null
}
```

| Champ | Sens |
|---|---|
| `typeContrat` | type d'offre : `STAGE`, `EMPLOI`, `FORMATION` ou `AUTRE` (nom gardé pour ne rien casser) |
| `contrat` | `CDI`, `CDD` ou `null` |
| `lieu` | ex. « Dakar », « En ligne » (100 caractères au plus) |
| `duree` | texte court, ex. « 6 mois » (50 caractères au plus) |
| `missions` | liste ordonnée de phrases (20 au plus, 300 caractères chacune), `[]` s'il n'y en a pas |
| `pdfDisponible` | `true` si un PDF peut être téléchargé avec `GET /offres/{id}/pdf` |
| `dateCloture` | clôture manuelle : sa date ; expiration : la date limite ; sinon `null` |

## GET /offres

Liste paginée, la plus récente d'abord. Chaque élément contient `id`, `titre`, `typeContrat`, `organisation`,
`dateLimite`, `datePublication`, `statut` et les champs du prototype (`lieu`, `duree`, `contrat`, `missions`,
`lienSite`, `emailContact`, `pdfDisponible`, `dateCloture`).

| Paramètre | Effet |
|---|---|
| `type` | `STAGE`, `EMPLOI`, `FORMATION` ou `AUTRE` ; une autre valeur répond 400 |
| `formation` | identifiant d'une formation ciblée |
| `motCle` | recherche dans le titre, l'organisation et la description (100 caractères au plus) |
| `mesFormations=true` | seulement les offres de mes formations validées (participant) |
| `statut` | ADMIN seulement : `ACTIVE`, `CLOTUREE` ou `EXPIREE` |
| `tri` | (lot 14) `RECENTES` (par défaut : la plus récente d'abord) ou `DATE_LIMITE` (la date limite la plus proche d'abord, les offres sans date limite à la fin) ; une autre valeur répond 400 |
| `page`, `size` | pagination ; le prototype affiche 6 offres par page : `?size=6` (100 au plus) |

Tous les filtres se combinent, par exemple `GET /offres?type=EMPLOI&formation=2&tri=DATE_LIMITE&size=6`.

## GET /offres/compteurs (lot 14)

Rôle : tout utilisateur connecté. Nombre d'offres par type, pour les onglets « Toutes 24 · Stages 9 · Emplois 7… ».
Mêmes paramètres et mêmes droits que la liste, sauf `type`, `tri` et la pagination : `formation`, `motCle`,
`mesFormations=true` (participant) et `statut` (ADMIN seulement, sinon 403). `tous` est toujours égal au
`totalElements` de `GET /offres` avec les mêmes filtres. Mis en cache comme la liste (30 s au plus, vidé à chaque
publication ou modification d'offre).

Réponse **200** :

```json
{ "tous": 24, "stage": 9, "emploi": 7, "formation": 6, "autre": 2 }
```

## POST /offres (ADMIN)

**En JSON** (comme avant) :

```json
{
  "titre": "Développeur Angular", "organisation": "Orange", "typeContrat": "EMPLOI",
  "description": "Rejoindre l'équipe web…", "competencesRequises": "Angular",
  "dateLimite": "2027-01-31T23:59:00", "formationsIds": [2],
  "lieu": "Dakar", "duree": "6 mois", "contrat": "CDI",
  "missions": ["Développer les écrans", "Écrire les tests"],
  "lienSite": "https://exemple.com/postuler", "emailContact": "rh@exemple.com"
}
```

**En multipart** (`multipart/form-data`), pour joindre le PDF dès la création :
- partie `offre` : le même JSON, envoyé avec le type `application/json` (en Angular : `new Blob([JSON.stringify(offre)], { type: 'application/json' })`) ;
- partie `pdf` (facultative) : le fichier PDF.

Si le PDF est refusé, l'offre n'est pas créée.

| Code | Cas |
|---|---|
| **201** | offre créée |
| **400** | champ invalide, aucun moyen de candidater, lien qui n'est pas en https, e-mail invalide, PDF refusé (pas un PDF, plus de 10 Mo) |
| **403** | l'utilisateur n'est pas ADMIN |

Les espaces autour des textes sont retirés, et les missions vides sont ignorées.

## PUT /offres/{id} et PATCH /offres/{id} (ADMIN)

- **`PUT`** remplace toute l'offre, avec le même JSON que la création. Le PDF déjà attaché ne change pas et compte comme moyen de candidater.
- **`PATCH`** ne modifie que les champs envoyés :
  - pour `lieu`, `duree`, `lienSite` et `emailContact`, une chaîne vide efface le champ ;
  - `"missions": []` efface les missions.

## PATCH /offres/{id}/cloture (ADMIN)

Passe l'offre à `CLOTUREE` et enregistre `dateCloture`. Une offre dont la date limite est dépassée passe seule
à `EXPIREE` (tâche toutes les 15 minutes) ; sa `dateCloture` est alors sa date limite.

## PDF de l'offre

### POST /offres/{id}/pdf (ADMIN)

Multipart, partie `fichier`. Ajoute ou remplace le PDF ; renvoie l'offre (`pdfDisponible: true`).
Mêmes contrôles que pour les attestations : PDF seulement (vérifié sur le contenu du fichier), 10 Mo au plus.

| Code | Cas |
|---|---|
| **200** | PDF enregistré |
| **400** | fichier vide, pas un PDF, ou plus de 10 Mo |
| **403** | l'utilisateur n'est pas ADMIN |
| **404** | offre introuvable |

### DELETE /offres/{id}/pdf (ADMIN)

| Code | Cas |
|---|---|
| **204** | PDF supprimé |
| **404** | offre introuvable, ou offre sans PDF |
| **409** | le PDF est le seul moyen de candidater : ajoutez d'abord un lien ou un e-mail |

### GET /offres/{id}/pdf

Tout utilisateur connecté. Renvoie le fichier (`application/pdf`) en pièce jointe, avec son nom d'origine.
**404** si l'offre n'existe pas ou n'a pas de PDF.

Les PDF sont rangés hors de la base, dans le dossier `OFFRES_DOSSIER` (`backend/donnees/offres` par défaut),
sauvegardé chaque nuit comme les attestations (voir `docs/sauvegarde.md`).
