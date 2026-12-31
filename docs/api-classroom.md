# API du Classroom

Ce document décrit les adresses du Classroom d'un groupe pour le frontend (écrans D02, D19, M02 et M18).
Toutes les erreurs suivent le format commun : `{ "date", "code", "message", "champs" }`.

## Règles communes

Chaque groupe (promotion) peut avoir **un parcours**, découpé en **modules** ordonnés, chacun avec des
**ressources** ordonnées :

| Type | Contenu |
|---|---|
| `VIDEO` | lien https vers une vidéo hébergée ailleurs (YouTube, Vimeo…), `dureeMinutes` facultative ; pas d'envoi de vidéo |
| `PDF` | fichier PDF envoyé sur la plateforme (10 Mo au plus), `pages` facultatif, saisi par le formateur |
| `LIEN` | lien https |

| Qui | Droits |
|---|---|
| membres du groupe, administrateur | voir le Classroom et suivre leur progression ; les autres reçoivent **404** |
| administrateur, FORMATEUR et FORMATEUR_REFERENT du groupe | gérer le parcours, les modules et les ressources ; un autre membre (participant, intervenant) reçoit **403** |

## GET /groupes/{id}/classroom

Le Classroom du groupe et **ma** progression.

```json
{
  "groupeId": 4,
  "parcours": { "titre": "Parcours Full Stack", "description": "De zéro à la mise en production" },
  "progression": { "terminees": 8, "total": 20, "pourcentage": 40 },
  "prochaineRessource": {
    "id": 31, "moduleId": 7, "type": "VIDEO", "titre": "Les signaux", "dureeMinutes": 12, "pages": null,
    "etat": "A_VOIR", "dateAjout": "2026-12-28T09:00:00"
  },
  "modules": [
    {
      "id": 6, "ordre": 0, "titre": "Les bases", "etat": "TERMINE", "terminees": 5, "total": 5,
      "ressources": [ { "id": 21, "moduleId": 6, "type": "PDF", "titre": "Support", "dureeMinutes": null,
                        "pages": 12, "etat": "TERMINE", "dateAjout": "2026-12-20T09:00:00" } ]
    },
    { "id": 7, "ordre": 1, "titre": "Angular", "etat": "EN_COURS", "terminees": 3, "total": 8, "ressources": [] },
    { "id": 8, "ordre": 2, "titre": "Spring", "etat": "A_VENIR", "terminees": 0, "total": 7, "ressources": [] }
  ]
}
```

- **`parcours`** vaut `null` tant que le parcours n'est pas créé ; `modules` est alors vide.
- **`progression`** : « 8 ressources sur 20 », « 40 % ». Le pourcentage est arrondi à l'entier.
- **`prochaineRessource`** : la première ressource non terminée, dans l'ordre des modules puis des ressources (bouton « Continuer »). `null` quand tout est terminé.
- **`etat` d'un module** :
  - `TERMINE` : toutes ses ressources sont terminées ;
  - `EN_COURS` : le premier module non terminé (même à 0 %), qui contient la prochaine ressource ;
  - `A_VENIR` : les modules suivants, et un module sans ressource.
- **`etat` d'une ressource** : `TERMINE` ou `A_VOIR`.

## GET /ressources/{id}

Le détail d'une ressource.

```json
{
  "id": 31, "groupeId": 4, "moduleId": 7, "moduleTitre": "Angular",
  "type": "VIDEO", "titre": "Les signaux", "description": "Prise en main des signaux.",
  "url": "https://youtube.com/watch?v=abc", "dureeMinutes": 12, "pages": null, "pdfUrl": null,
  "etat": "A_VOIR", "dateAjout": "2026-12-28T09:00:00",
  "ressourcesLiees": [ { "id": 30, "titre": "Les composants", "etat": "TERMINE", "…": "…" } ],
  "ressourceSuivante": { "id": 32, "titre": "Les formulaires", "etat": "A_VOIR", "…": "…" },
  "formateurReferent": { "id": 12, "nom": "Kaboré", "prenom": "Paul" }
}
```

- **`ressourcesLiees`** : les autres ressources du même module.
- **`ressourceSuivante`** : la suivante dans l'ordre du parcours, ou `null`.
- **`formateurReferent`** : le FORMATEUR_REFERENT du groupe (lot 1), sans e-mail, ou `null`.
- **`pdfUrl`** (PDF seulement) : l'adresse à charger avec le jeton.

**404** « Ressource introuvable. » si elle n'existe pas ou si je ne suis pas membre du groupe.

## GET /groupes/{id}/classroom/recentes?limite=2

Les dernières ressources ajoutées (« Ajoutée il y a 2 jours », avec `dateAjout`). `limite` vaut 2 par défaut, de 1 à 10.

## GET /ressources/{id}/pdf

Renvoie le PDF (`application/pdf`), affiché dans le navigateur (`Content-Disposition: inline`), avec :
- `Cache-Control: private, max-age=86400` ;
- un `ETag` : avec `If-None-Match` et le même ETag, la réponse est **304**. Un PDF remplacé a un nouvel ETag.

Comme pour les images des publications, une balise `<iframe src>` ou un lien direct n'envoie pas le jeton.
Le frontend charge donc le fichier avec `HttpClient` (`responseType: 'blob'`), puis l'affiche avec
`URL.createObjectURL` (voir l'exemple Angular dans `docs/api-publications.md`).

## Progression

| Route | Réponse |
|---|---|
| `PUT /ressources/{id}/terminee` | « Marquer comme terminé » : **200** avec ma progression `{ "terminees": 9, "total": 20, "pourcentage": 45 }` ; répété, aucun doublon |
| `DELETE /ressources/{id}/terminee` | annule : **200** avec ma progression |

## Gestion (administrateur, formateurs du groupe)

| Route | Corps | Réponse |
|---|---|---|
| `PUT /groupes/{id}/classroom` | `{ "titre": "Parcours Full Stack", "description": "…" }` | **200**, le Classroom ; crée le parcours s'il n'existe pas |
| `DELETE /groupes/{id}/classroom` | — | **204** ; supprime le parcours, ses modules, ses ressources, leurs fichiers et toute la progression ; **404** s'il n'y a pas de parcours |
| `POST /groupes/{id}/classroom/modules` | `{ "titre": "Angular" }` | **201**, le module ajouté à la fin ; crée le parcours s'il manque (titre : l'intitulé du groupe) |
| `PUT /classroom/modules/{id}` | `{ "titre": "…" }` | **200** |
| `DELETE /classroom/modules/{id}` | — | **204** ; supprime ses ressources, leurs fichiers et la progression |
| `PUT /groupes/{id}/classroom/modules/ordre` | `{ "ids": [8, 6, 7] }` | **200**, le Classroom ; la liste doit contenir exactement tous les modules (**400** sinon) |
| `POST /classroom/modules/{id}/ressources` | voir ci-dessous | **201**, le détail de la ressource ajoutée à la fin du module |
| `PUT /ressources/{id}` | même corps ; le type ne change pas | **200** ; un nouveau PDF remplace l'ancien |
| `DELETE /ressources/{id}` | — | **204** ; supprime son fichier et la progression qui la concerne |
| `PUT /classroom/modules/{id}/ressources/ordre` | `{ "ids": [33, 31, 32] }` | **200**, le Classroom |

**Ressource vidéo ou lien** (JSON) :

```json
{ "type": "VIDEO", "titre": "Les signaux", "description": "…", "url": "https://youtube.com/watch?v=abc",
  "dureeMinutes": 12 }
```

**Ressource PDF** (`multipart/form-data`) :
- partie `ressource` : `{ "type": "PDF", "titre": "Support du module", "pages": 12 }`, avec le type `application/json` ;
- partie `pdf` : le fichier.

| Code | Cas |
|---|---|
| **400** | titre vide, vidéo ou lien sans adresse https, PDF sans fichier, fichier qui n'est pas un PDF ou de plus de 10 Mo, adresse donnée pour un PDF, fichier envoyé pour une vidéo ou un lien, changement de type, durée ou pages < 1 |
| **403** | je ne suis ni administrateur ni formateur du groupe |
| **404** | groupe, module ou ressource introuvable, ou groupe dont je ne suis pas membre |

`dureeMinutes` n'est gardée que pour une vidéo, et `pages` que pour un PDF.

## Supprimer un groupe

Un groupe qui a un parcours Classroom ne peut pas être supprimé : `DELETE /groupes/{id}` répond **409**,
« Impossible de supprimer ce groupe : supprimez d'abord son parcours Classroom. ». Supprimez d'abord le parcours
avec `DELETE /groupes/{id}/classroom`.

## Notifications (plus tard)

Ce lot n'envoie rien. Après chaque ajout de ressource, le backend publie l'événement interne
`RessourceAjoutee(ressourceId, groupeId, auteurId)`, que le lot des notifications écoutera.

Les PDF sont rangés dans le dossier `CLASSROOM_DOSSIER` (`backend/donnees/classroom` par défaut),
sauvegardé chaque nuit comme les attestations (voir `docs/sauvegarde.md`).
