# API du fil de la communauté (publications)

Ce document décrit les adresses du fil de la communauté pour le frontend (écrans D01, D07, D16, M01, M10 et M15).
Toutes les erreurs suivent le format commun : `{ "date", "code", "message", "champs" }`.

> **Étape A** (ce document) : publications, catégories, image, j'aime, signets, compteurs et contributions.
> **Étape B** (à venir) : commentaires, sondages et mentions.

## Règles communes

**Qui voit quelle publication :**
- une publication sans groupe (`groupe: null`) est visible par toute la communauté ;
- une publication de groupe n'est visible que par les membres de ce groupe ;
- l'administrateur voit tout.

Une publication qu'on ne peut pas voir répond **404**, comme si elle n'existait pas.

**Qui peut publier :**

| Où | Qui |
|---|---|
| dans un groupe | ses membres, et l'administrateur (même s'il n'en est pas membre) ; un groupe dont je ne suis pas membre répond 404 |
| pour toute la communauté (`groupeId` vide) | l'administrateur seulement (403 sinon) |
| dans une catégorie réservée (« Annonces ODC ») | l'administrateur seulement (403 sinon) |

**Qui peut modifier ou supprimer :**
- **modifier** : seulement l'auteur ;
- **supprimer** : l'auteur, l'administrateur, et un MODERATEUR, FORMATEUR ou FORMATEUR_REFERENT du groupe de la publication (pas un INTERVENANT).

Chaque publication renvoie `peutModifier` et `peutSupprimer`, pour afficher ou cacher les menus.

**Pièce jointe :** une seule par publication, soit une **image** (JPG, PNG ou WebP, 5 Mo au plus), soit un **lien** (https).
Le sondage viendra à l'étape B. Vidéo et fichier : plus tard.

## Une publication

```json
{
  "id": 42,
  "auteur": { "id": 7, "nom": "Ouédraogo", "prenom": "Awa", "role": "PARTICIPANT", "roleGroupe": "MODERATEUR" },
  "categorie": { "id": 2, "libelle": "Entraide", "ordre": 2, "reserveeAdmin": false },
  "groupe": { "id": 4, "intitule": "Full Stack 2026" },
  "titre": "Un bon tuto sur les signaux ?",
  "texte": "Je cherche un tutoriel clair sur les signaux Angular…",
  "texteTronque": false,
  "lien": null,
  "image": { "url": "/publications/42/image", "type": "PNG" },
  "nombreJaime": 5,
  "nombreCommentaires": 0,
  "jaime": true,
  "enregistree": false,
  "peutModifier": true,
  "peutSupprimer": true,
  "dateCreation": "2026-12-30T10:15:00",
  "dateModification": null
}
```

- **`auteur`** : jamais d'adresse e-mail. `roleGroupe` donne le rôle de l'auteur dans le groupe de la publication, ou `null`.
- **`texte`** : dans le fil, un extrait de 300 caractères au plus ; `texteTronque: true` s'il est coupé (afficher « Lire la suite »). Dans le détail, le texte complet.
- **`image` et `lien`** : jamais remplis ensemble.
- **`nombreCommentaires`** : vaut 0 jusqu'à l'étape B.

## Lecture

### GET /publications

Renvoie le fil paginé, la plus récente d'abord. Sans `groupe`, le fil contient mes groupes et toute la communauté.

| Paramètre | Effet |
|---|---|
| `groupe` | seulement ce groupe (404 si je n'en suis pas membre) |
| `categorie` | seulement cette catégorie |
| `page`, `size` | pagination (20 par défaut, 100 au plus) |

### GET /publications/compteurs?groupe=

Renvoie le nombre de publications visibles, pour les puces « Tout 24 · Entraide 8 … ». Toutes les catégories sont présentes, dans leur ordre, même à 0.

```json
{
  "total": 24,
  "parCategorie": [
    { "categorieId": 1, "libelle": "Annonces ODC", "nombre": 3 },
    { "categorieId": 2, "libelle": "Entraide", "nombre": 8 },
    { "categorieId": 3, "libelle": "Victoires", "nombre": 0 }
  ]
}
```

### GET /publications/{id}

Le détail d'une publication, avec le texte complet.

### GET /membres/{id}/contributions?limite=3

« Contributions · 12 » du profil (D06) : seulement les publications de ce membre que je peux voir.
`limite` vaut 3 par défaut, de 1 à 10. **404** si le membre n'est pas un compte actif.

```json
{ "nombre": 12, "dernieres": [ { "id": 42, "titre": "…", "…": "…" } ] }
```

### GET /moi/publications-enregistrees

Renvoie mes signets, paginés, le dernier enregistré d'abord. Une publication que je ne peux plus voir (par exemple si j'ai quitté le groupe) n'y apparaît pas. La route est ouverte à tout utilisateur connecté, administrateurs compris.

## L'image d'une publication

### GET /publications/{id}/image

Renvoie le fichier (`image/jpeg`, `image/png` ou `image/webp`), avec :
- `Cache-Control: private, max-age=86400` : le navigateur garde l'image 24 heures ;
- `ETag` : si l'en-tête `If-None-Match` contient ce même ETag, la réponse est **304** (rien à retélécharger).

Une image remplacée a un nouvel ETag. **404** si la publication est invisible ou n'a pas d'image.

### Afficher l'image dans Angular

Une balise `<img src="/api/publications/42/image">` **n'envoie pas le jeton** : la réponse serait 401.
Il faut donc charger l'image avec `HttpClient`, qui passe par l'intercepteur du jeton, en `blob`, puis l'afficher avec une adresse locale créée par `URL.createObjectURL` :

```ts
// image-publication.ts
import { Component, DestroyRef, inject, input, signal, effect } from '@angular/core';
import { HttpClient } from '@angular/common/http';

@Component({
  selector: 'app-image-publication',
  template: `@if (adresse()) { <img [src]="adresse()" alt="Image de la publication" /> }`,
})
export class ImagePublication {
  private readonly http = inject(HttpClient);
  readonly url = input.required<string>();          // ex. publication.image.url
  readonly adresse = signal<string | null>(null);

  constructor() {
    effect((nettoyage) => {
      const abonnement = this.http
        .get(`/api${this.url()}`, { responseType: 'blob' })
        .subscribe((fichier) => this.adresse.set(URL.createObjectURL(fichier)));
      nettoyage(() => {
        abonnement.unsubscribe();
        const ancienne = this.adresse();
        if (ancienne) URL.revokeObjectURL(ancienne);   // libère la mémoire
      });
    });
  }
}
```

Le navigateur garde la réponse en cache, ce qui évite de retélécharger l'image pendant 24 heures. Lui seul gère l'ETag et le 304 ; le frontend n'a rien à faire.

## Écriture

### POST /publications

**En JSON** :

```json
{
  "categorieId": 2,
  "groupeId": 4,
  "titre": "Un bon tuto sur les signaux ?",
  "texte": "Je cherche un tutoriel clair sur les signaux Angular.",
  "lien": "https://angular.dev/guide/signals"
}
```

**En multipart** (`multipart/form-data`), pour joindre une image :
- partie `publication` : le même JSON, avec le type `application/json` (en Angular : `new Blob([JSON.stringify(publication)], { type: 'application/json' })`) ;
- partie `image` (facultative) : le fichier JPG, PNG ou WebP.

Si l'image est refusée, la publication n'est pas créée.

| Code | Cas |
|---|---|
| **201** | publication créée |
| **400** | texte vide ou trop long (5 000), titre trop long (150), lien qui n'est pas en https, image **et** lien, image refusée (pas JPG/PNG/WebP, plus de 5 Mo) |
| **403** | publication pour toute la communauté ou catégorie réservée, par un participant |
| **404** | groupe dont je ne suis pas membre, ou catégorie introuvable |

### PUT /publications/{id} (l'auteur)

- **Corps** : le même que la création, en JSON ou en multipart pour remplacer l'image.
- **Retirer l'image** : `"retirerImage": true`.
- **Groupe** : il ne change pas, `groupeId` est ignoré.
- **Erreurs** : **403** si je ne suis pas l'auteur ; mêmes contrôles qu'à la création.

### DELETE /publications/{id}

**204**. **403** si je n'ai pas le droit (voir les règles communes). Les j'aime, les signets et l'image sont supprimés avec la publication.

Un groupe qui a des publications ne peut pas être supprimé : `DELETE /groupes/{id}` répond **409**,
« Impossible de supprimer ce groupe : des publications y sont rattachées. ».

## J'aime et signets

| Route | Réponse |
|---|---|
| `PUT /publications/{id}/reaction` | **200** `{ "jaime": true, "nombreJaime": 6 }` ; répété, aucun doublon |
| `DELETE /publications/{id}/reaction` | **200** `{ "jaime": false, "nombreJaime": 5 }` |
| `PUT /publications/{id}/enregistrement` | **204** ; répété, aucun doublon |
| `DELETE /publications/{id}/enregistrement` | **204** |

## Catégories

| Route | Qui | Réponse |
|---|---|---|
| `GET /publications/categories` | tout utilisateur connecté | liste dans l'ordre d'affichage |
| `POST /publications/categories` | ADMIN | **201** ; `{ "libelle": "Événements", "ordre": 6, "reserveeAdmin": false }` (`ordre` facultatif : à la fin) ; **409** si le libellé existe déjà |
| `PUT /publications/categories/{id}` | ADMIN | renommage, ordre, réservation (`ordre` et `reserveeAdmin` absents : inchangés) |
| `DELETE /publications/categories/{id}` | ADMIN | **204**, ou **409** si des publications l'utilisent |

Catégories de départ :
1. Annonces ODC (réservée aux administrateurs)
2. Entraide
3. Victoires
4. Question
5. Ressource

## Notifications (plus tard)

Ce lot n'envoie rien. Après chaque création, le backend publie l'événement interne
`PublicationCreee(publicationId, auteurId, groupeId)`, que le lot des notifications écoutera.

Les images sont rangées dans le dossier `PUBLICATIONS_DOSSIER` (`backend/donnees/publications` par défaut),
sauvegardé chaque nuit comme les attestations (voir `docs/sauvegarde.md`).
