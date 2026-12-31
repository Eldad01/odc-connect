# API des médias d'un groupe (bannière, vidéo de présentation, galerie)

Lot 14, étape B. Un groupe (une promotion, par exemple « Full Stack 2026 ») peut avoir :
- une **bannière** : une image JPG, PNG ou WebP de 5 Mo au plus ;
- une **vidéo de présentation** : un lien https (YouTube, Vimeo…), avec une durée et un auteur facultatifs ;
- une **galerie** : 30 photos au plus (JPG, PNG ou WebP, 5 Mo chacune), avec une légende de 150 caractères au plus.

Toutes les routes demandent d'être connecté (jeton dans `Authorization`).

## Règles communes

**Qui voit :** les membres du groupe (comptes ACTIF) et l'administrateur. Pour les autres, toutes les routes répondent **404**, comme si le groupe n'existait pas.

**Qui gère :** l'administrateur (même s'il n'est pas membre) et les membres du groupe dont le rôle est `FORMATEUR` ou `FORMATEUR_REFERENT`. Un autre membre (`MEMBRE`, `MODERATEUR`, `INTERVENANT`) reçoit **403** « Seuls l'administrateur et les formateurs du groupe gèrent ses médias. ».

**Fichiers :**
- le type est vérifié sur le **contenu réel** du fichier (pas seulement sur son nom ou son type annoncé) ;
- le fichier est enregistré sous un **nom aléatoire**, dans le dossier `app.groupes.dossier` (`GROUPES_DOSSIER`, `./donnees/groupes` par défaut, `/donnees/groupes` en production, sauvegardé chaque nuit : voir `docs/sauvegarde.md`) ;
- un fichier remplacé ou supprimé est effacé du disque **après la validation** en base ; si l'action est annulée, le nouveau fichier est effacé et l'ancien reste ;
- supprimer le groupe efface sa bannière et toutes ses photos.

**Cache :** les images sont renvoyées avec `Cache-Control: private, max-age=86400` (24 heures) et un `ETag`. Si la requête contient `If-None-Match` avec le même ETag, la réponse est **304** (rien à retélécharger). Une image remplacée a un nouvel ETag.

## Dans le détail du groupe : GET /groupes/{id}

Le détail du groupe contient quatre champs de plus :

```json
{
  "id": 4,
  "intitule": "Full Stack 2026",
  "formation": { "id": 2, "intitule": "Développement web" },
  "description": "Promotion 2026 du parcours Full Stack.",
  "dateCreation": "2026-09-01T09:00:00",
  "nombreMembres": 25,
  "nombreEnLigne": 4,
  "monRole": "MEMBRE",
  "encadrement": [ … ],
  "banniere": { "url": "/groupes/4/banniere?v=3f2a9c1e-5b7d-4e0a-9f61-2c8d7b4a1e90", "type": "PNG" },
  "video": {
    "url": "https://www.youtube.com/watch?v=presentation",
    "dureeMinutes": 8,
    "auteur": { "id": 12, "nom": "Kaboré", "prenom": "Paul" },
    "roleAuteur": "FORMATEUR_REFERENT"
  },
  "nombrePhotos": 12,
  "nombreRessources": 20
}
```

- **`banniere`** : `null` s'il n'y en a pas. L'adresse change (`?v=…`) à chaque nouvelle bannière : le frontend sait qu'il doit la recharger.
- **`video`** : `null` s'il n'y en a pas. `dureeMinutes` peut être `null`. `auteur` (jamais d'e-mail) et `roleAuteur` sont `null` s'il n'y a pas d'auteur, si l'auteur a quitté le groupe ou si son compte a été supprimé.
- **`nombrePhotos`** : nombre de photos de la galerie.
- **`nombreRessources`** : nombre de ressources du Classroom du groupe (vidéos, PDF et liens), 0 s'il n'a pas de parcours.

## Bannière

| Route | Qui | Corps | Réponse |
|---|---|---|---|
| `GET /groupes/{id}/banniere` | membres, admin | — | **200**, l'image (`image/jpeg`, `image/png` ou `image/webp`) ; **304** si l'ETag n'a pas changé ; **404** s'il n'y a pas de bannière |
| `PUT /groupes/{id}/banniere` | admin, formateurs | `multipart/form-data`, partie `image` | **200**, `{ "url": "/groupes/4/banniere?v=…", "type": "WEBP" }` ; l'ancienne bannière est effacée |
| `DELETE /groupes/{id}/banniere` | admin, formateurs | — | **204** |

Erreurs du `PUT` : **400** « L'image doit être au format JPG, PNG ou WebP. », « L'image ne doit pas dépasser 5 Mo. ».

## Vidéo de présentation

| Route | Qui | Corps | Réponse |
|---|---|---|---|
| `PUT /groupes/{id}/video` | admin, formateurs | voir ci-dessous | **200**, la vidéo (même forme que `video` du détail) |
| `DELETE /groupes/{id}/video` | admin, formateurs | — | **204** |

```json
{ "url": "https://www.youtube.com/watch?v=presentation", "dureeMinutes": 8, "auteurId": 12 }
```

- **`url`** : obligatoire, https, 500 caractères au plus. La vidéo n'est pas envoyée au serveur.
- **`dureeMinutes`** : facultative, de 1 à 1 440.
- **`auteurId`** : facultatif ; doit être un membre du groupe au compte ACTIF.

Erreurs : **400** « Le lien de la vidéo doit être une adresse https valide. », « L'auteur de la vidéo doit être membre du groupe. », lien absent, durée hors limites.

## Galerie

| Route | Qui | Corps | Réponse |
|---|---|---|---|
| `GET /groupes/{id}/photos` | membres, admin | — | **200**, la liste des photos, la plus récente d'abord (30 au plus, pas de pagination) |
| `POST /groupes/{id}/photos` | admin, formateurs | `multipart/form-data` : partie `image`, champ `legende` facultatif | **201**, la photo, avec l'en-tête `Location` |
| `PATCH /groupes/{id}/photos/{photoId}` | admin, formateurs | `{ "legende": "Promotion 2026" }` | **200**, la photo ; une légende vide la retire |
| `DELETE /groupes/{id}/photos/{photoId}` | admin, formateurs | — | **204** ; le fichier est effacé |
| `GET /groupes/{id}/photos/{photoId}/image` | membres, admin | — | **200**, l'image ; **304** si l'ETag n'a pas changé |

Une photo :

```json
{
  "id": 31,
  "url": "/groupes/4/photos/31/image",
  "type": "JPG",
  "legende": "Remise des certificats",
  "dateAjout": "2026-12-20T16:30:00",
  "ajouteePar": { "id": 12, "nom": "Kaboré", "prenom": "Paul" }
}
```

- La légende est enregistrée sans les espaces autour ; 150 caractères au plus.
- `ajouteePar` est `null` si le compte a été supprimé.

Erreurs :
- **400** : image refusée (type, 5 Mo), « La légende ne doit pas dépasser 150 caractères. » ;
- **404** : photo inconnue ou d'un autre groupe ;
- **409** : « La galerie a déjà 30 photos : supprimez-en une avant d'en ajouter une autre. ». La limite est vérifiée sur le groupe verrouillé : deux ajouts en même temps ne la dépassent pas.

## Afficher la bannière et la galerie dans Angular

Une balise `<img src="/api/groupes/4/banniere">` **n'envoie pas le jeton** : la réponse serait 401.
Il faut charger l'image avec `HttpClient` (qui passe par l'intercepteur du jeton) en `blob`, puis l'afficher avec une adresse locale créée par `URL.createObjectURL`, et la libérer avec `URL.revokeObjectURL` quand elle ne sert plus.

Un petit composant réutilisable, pour la bannière comme pour chaque photo :

```ts
// image-protegee.ts
import { Component, inject, input, signal, effect } from '@angular/core';
import { HttpClient } from '@angular/common/http';

@Component({
  selector: 'app-image-protegee',
  template: `@if (adresse()) { <img [src]="adresse()" [alt]="texte()" /> }`,
})
export class ImageProtegee {
  private readonly http = inject(HttpClient);
  readonly url = input.required<string>();   // ex. groupe.banniere.url ou photo.url
  readonly texte = input('');                // texte alternatif (légende)
  readonly adresse = signal<string | null>(null);

  constructor() {
    // Se relance quand l'url change (nouvelle bannière : nouveau « ?v= »).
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

La bannière :

```html
@if (groupe().banniere; as banniere) {
  <app-image-protegee [url]="banniere.url" texte="Bannière du groupe" />
}
```

La galerie :

```ts
photos = toSignal(
  this.http.get<PhotoGroupe[]>(`/api/groupes/${this.groupeId}/photos`),
  { initialValue: [] },
);
```

```html
<div class="galerie">
  @for (photo of photos(); track photo.id) {
    <figure>
      <app-image-protegee [url]="photo.url" [texte]="photo.legende ?? ''" />
      @if (photo.legende) { <figcaption>{{ photo.legende }}</figcaption> }
    </figure>
  }
</div>
```

Envoyer une photo :

```ts
ajouterPhoto(fichier: File, legende: string) {
  const donnees = new FormData();
  donnees.append('image', fichier);
  if (legende) donnees.append('legende', legende);
  return this.http.post<PhotoGroupe>(`/api/groupes/${this.groupeId}/photos`, donnees);
}
```

Le navigateur garde les images en cache pendant 24 heures et gère lui-même l'ETag et le 304 : le frontend n'a rien à faire.

## Supprimer un groupe

Supprimer un groupe (`DELETE /groupes/{id}`, administrateur) supprime aussi sa galerie et sa bannière, et efface leurs fichiers du disque après la validation. Les règles existantes ne changent pas (**409** si le groupe a des membres, des événements, des publications ou un parcours Classroom).

## Journal des administrateurs

Les actions sur les médias d'un groupe ne sont pas tracées dans le journal des administrateurs (`docs/api-journal-admin.md`) : ce sont des contenus courants du groupe, comme les ressources du Classroom.
