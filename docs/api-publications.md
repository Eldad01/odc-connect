# API du fil de la communauté (publications)

Ce document décrit les adresses du fil de la communauté pour le frontend (écrans D01, D07, D16, M01, M10 et M15).
Toutes les erreurs suivent le format commun : `{ "date", "code", "message", "champs" }`.

> **Étape A** : publications, catégories, image, j'aime, signets, compteurs et contributions.
> **Étape B** : commentaires, sondages et mentions (voir la partie B, plus bas).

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

**Pièce jointe :** une seule par publication, au choix :
- une **image** (JPG, PNG ou WebP, 5 Mo au plus) ;
- un **lien** (https) ;
- un **sondage** (partie B) ;
- une **vidéo** (lot 14) : un lien https (YouTube, Vimeo…), avec une durée facultative en minutes (1 à 1 440) ; la vidéo n'est pas envoyée au serveur ;
- un **fichier** (lot 14) : un PDF de 10 Mo au plus, type vérifié sur le contenu réel du fichier.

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
  "dateModification": null,
  "sondage": null,
  "video": null,
  "fichier": null,
  "mentions": [ { "id": 9, "nom": "Sawadogo", "prenom": "Moussa" } ],
  "dernierCommentaire": {
    "id": 81, "auteur": { "id": 9, "nom": "Sawadogo", "prenom": "Moussa" },
    "extrait": "Regarde la documentation officielle, la partie sur computed…",
    "dateCreation": "2026-12-30T11:02:00"
  }
}
```

- **`auteur`** : jamais d'adresse e-mail. `roleGroupe` donne le rôle de l'auteur dans le groupe de la publication, ou `null`.
- **`texte`** : dans le fil, un extrait de 300 caractères au plus ; `texteTronque: true` s'il est coupé (afficher « Lire la suite »). Dans le détail, le texte complet.
- **`image`, `lien`, `sondage`, `video` et `fichier`** : un seul des cinq est rempli.
- **`video`** (lot 14) : `{ "url": "https://www.youtube.com/watch?v=abc", "dureeMinutes": 12 }` ; `dureeMinutes` peut être `null`.
- **`fichier`** (lot 14) : `{ "url": "/publications/42/fichier", "nomOrigine": "Programme atelier.pdf", "taille": 245760 }` (taille en octets).
- **`nombreCommentaires`** : compte les commentaires et leurs réponses. Un commentaire gardé « supprimé » ne compte pas, mais ses réponses, si.
- **`mentions`** : les personnes mentionnées, sans e-mail.
- **`dernierCommentaire`** (lot 14) : le commentaire le plus récent (principal ou réponse), pour l'afficher sous la publication dans le fil : auteur sans e-mail, `extrait` de 150 caractères au plus (terminé par « … » s'il est coupé), date. Un commentaire gardé « supprimé » n'est jamais choisi. `null` s'il n'y a aucun commentaire. Chargé en deux requêtes pour toute la page.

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

## Le PDF d'une publication (lot 14)

### GET /publications/{id}/fichier

Renvoie le PDF (`application/pdf`), avec `Content-Disposition: attachment` (nom d'origine du fichier), le même cache que l'image (`private, max-age=86400`) et un `ETag` (**304** si `If-None-Match` est le même). Un PDF remplacé a un nouvel ETag. **404** si la publication est invisible ou n'a pas de fichier.

Comme pour l'image, un simple lien `<a href>` n'envoie pas le jeton : télécharger avec `HttpClient` en `blob`, puis proposer le fichier.

```ts
telecharger(fichier: { url: string; nomOrigine: string }) {
  this.http.get(`/api${fichier.url}`, { responseType: 'blob' }).subscribe((contenu) => {
    const adresse = URL.createObjectURL(contenu);
    const lien = document.createElement('a');
    lien.href = adresse;
    lien.download = fichier.nomOrigine;
    lien.click();
    URL.revokeObjectURL(adresse);
  });
}
```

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

Pour une vidéo, à la place du lien : `"videoUrl": "https://www.youtube.com/watch?v=abc", "videoDureeMinutes": 12`.

**En multipart** (`multipart/form-data`), pour joindre une image :
- partie `publication` : le même JSON, avec le type `application/json` (en Angular : `new Blob([JSON.stringify(publication)], { type: 'application/json' })`) ;
- partie `image` (facultative) : le fichier JPG, PNG ou WebP ;
- partie `fichier` (facultative, lot 14) : le PDF.

Si l'image ou le PDF est refusé, la publication n'est pas créée et aucun fichier ne reste sur le disque.

| Code | Cas |
|---|---|
| **201** | publication créée |
| **400** | texte vide ou trop long (5 000), titre trop long (150), lien ou vidéo qui n'est pas en https, durée de vidéo sans lien ou hors de 1 à 1 440, plus d'une pièce jointe (image, lien, sondage, vidéo, fichier), image refusée (pas JPG/PNG/WebP, plus de 5 Mo), fichier refusé (« Le fichier joint doit être un PDF. », « Le fichier ne doit pas dépasser 10 Mo. »), sondage invalide, mention refusée |
| **403** | publication pour toute la communauté ou catégorie réservée, par un participant |
| **404** | groupe dont je ne suis pas membre, ou catégorie introuvable |

### PUT /publications/{id} (l'auteur)

- **Corps** : le même que la création, en JSON ou en multipart pour remplacer l'image (partie `image`) ou le PDF (partie `fichier`).
- **Retirer l'image** : `"retirerImage": true` ; **retirer le PDF** : `"retirerFichier": true`. L'ancien fichier est effacé du disque après la validation.
- **Lien et vidéo** : comme tous les champs du corps, ils sont remplacés ; absents, ils sont retirés.
- **Sondage** : il ne change plus après la création (le champ `sondage` est ignoré), et on ne peut pas ajouter d'image ni de lien à une publication qui en a un.
- **Mentions** : `"mentions": [ … ]` remplace la liste ; absentes (`null`), elles ne changent pas.
- **Groupe** : il ne change pas, `groupeId` est ignoré.
- **Erreurs** : **403** si je ne suis pas l'auteur ; mêmes contrôles qu'à la création.

### DELETE /publications/{id}

**204**. **403** si je n'ai pas le droit (voir les règles communes). Tout ce qui dépend de la publication est supprimé avec elle :
- les j'aime et les signets, l'image et le PDF (effacés du disque après la validation) ;
- les commentaires et leurs j'aime ;
- le sondage, ses options et ses votes ;
- les mentions.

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

## Partie B : commentaires

Tout compte actif qui voit la publication peut commenter. Il n'y a qu'**un seul niveau de réponses** :
une réponse à une réponse est rangée sous le commentaire principal.

### Un commentaire

```json
{
  "id": 81,
  "publicationId": 42,
  "parentId": null,
  "auteur": { "id": 9, "nom": "Sawadogo", "prenom": "Moussa", "role": "PARTICIPANT", "roleGroupe": "MEMBRE" },
  "texte": "Regarde la doc officielle, elle est très claire.",
  "supprime": false,
  "mentions": [ { "id": 7, "nom": "Ouédraogo", "prenom": "Awa" } ],
  "nombreJaime": 2,
  "jaime": false,
  "peutSupprimer": false,
  "dateCreation": "2026-12-30T11:02:00",
  "nombreReponses": 5,
  "reponses": [ { "id": 90, "parentId": 81, "texte": "Merci !", "…": "…" } ]
}
```

- **`reponses`** : les 3 réponses les plus récentes (les autres : `GET /commentaires/{id}/reponses`).
- **Commentaire principal supprimé qui a des réponses** : il garde sa place, avec `supprime: true` et `texte: null`. Afficher « Ce commentaire a été supprimé ».
- **Sans réponse** : un commentaire supprimé disparaît. Quand la dernière réponse d'un commentaire gardé « supprimé » disparaît, il disparaît aussi.

### Routes

| Route | Effet |
|---|---|
| `GET /publications/{id}/commentaires?tri=&page=&size=` | commentaires principaux avec leurs 3 dernières réponses ; (lot 14) `tri` : `RECENTS` (par défaut, le plus récent d'abord), `ANCIENS` (le plus ancien d'abord) ou `POPULAIRES` (le plus de « j'aime » d'abord, puis le plus récent) ; une autre valeur répond 400. Les réponses restent les plus récentes d'abord |
| `GET /commentaires/{id}/reponses?page=&size=` | toutes les réponses d'un commentaire, la plus récente d'abord |
| `POST /publications/{id}/commentaires` | `{ "texte": "…", "parentId": 81, "mentions": [7] }` ; **201** |
| `DELETE /commentaires/{id}` | **204** ; l'auteur, l'administrateur, ou un MODERATEUR, FORMATEUR ou FORMATEUR_REFERENT du groupe (403 sinon) |
| `PUT` / `DELETE /commentaires/{id}/reaction` | j'aime : **200** `{ "jaime": true, "nombreJaime": 3 }`, sans doublon |

| Code | Cas |
|---|---|
| **400** | texte vide ou de plus de 2 000 caractères, mention refusée |
| **404** | publication invisible, commentaire introuvable ou supprimé (j'aime) |
| **409** | réponse à un commentaire supprimé |

## Partie B : sondages

Un sondage est la pièce jointe d'une **nouvelle** publication :
- 2 à 5 options, différentes ;
- ouvert 3, 7 ou 14 jours ;
- il ne change plus ensuite.

```json
{
  "categorieId": 4, "groupeId": 4, "texte": "Votez pour le prochain atelier !",
  "sondage": { "question": "Quel atelier en février ?", "options": ["Angular", "Spring", "Docker"], "dureeJours": 7 }
}
```

### Le sondage dans la publication

```json
"sondage": {
  "question": "Quel atelier en février ?",
  "options": [
    { "id": 11, "libelle": "Angular", "votes": 12, "pourcentage": 60 },
    { "id": 12, "libelle": "Spring", "votes": 6, "pourcentage": 30 },
    { "id": 13, "libelle": "Docker", "votes": 2, "pourcentage": 10 }
  ],
  "nombreVotes": 20,
  "dateFin": "2027-01-06T10:15:00",
  "ouvert": true,
  "monVote": 11,
  "resultatsVisibles": true
}
```

- **Avant d'avoir voté** (`resultatsVisibles: false`) : on voit la question, les options et `nombreVotes`, mais `votes` et `pourcentage` valent `null`, pour ne pas influencer le vote.
- **Résultats visibles** : après avoir voté, une fois le sondage fermé, et toujours pour l'auteur et l'administrateur.
- **`pourcentage`** : arrondi à l'entier, donc la somme peut faire 99 ou 101.

### PUT /publications/{id}/sondage/vote

Corps `{ "optionId": 11 }`. Réponse **200** : le sondage, avec les résultats.

Un seul vote par membre, qu'on peut changer tant que le sondage est ouvert.

| Code | Cas |
|---|---|
| **400** | option qui n'est pas de ce sondage |
| **404** | publication invisible, ou sans sondage |
| **409** | « Le sondage est fermé. » |

### GET /publications/sondage-en-cours?groupe=

Pour l'encadré « Sondage de la semaine ». Renvoie la publication visible la plus récente dont le sondage est encore ouvert (**200**), ou **204** s'il n'y en a pas. Avec `groupe`, seulement dans ce groupe (404 si je n'en suis pas membre).

## Partie B : mentions

Une publication ou un commentaire peut mentionner des personnes : `"mentions": [7, 9]`, 20 au plus. Le texte n'est pas analysé : c'est le frontend qui affiche « @Prénom Nom » et qui envoie la liste.

| Publication | Personnes acceptées |
|---|---|
| d'un groupe | les membres actifs du groupe et les administrateurs actifs |
| de toute la communauté | tout compte actif |

- **Doublons et auteur** : ils sont retirés sans erreur.
- **Autre personne** : un compte suspendu ou un non-membre répond **400**.

## Notifications (plus tard)

Ce lot n'envoie rien. Le backend publie des événements internes, que le lot des notifications écoutera :

| Événement interne | Quand |
|---|---|
| `PublicationCreee(publicationId, auteurId, groupeId)` | après la création d'une publication |
| `CommentaireAjoute(commentaireId, publicationId, auteurId, parentId)` | après chaque commentaire |
| `MentionAjoutee(utilisateurId, auteurId, publicationId, commentaireId)` | pour chaque personne **nouvellement** mentionnée (`commentaireId` vide pour une publication) |

Les images sont rangées dans le dossier `PUBLICATIONS_DOSSIER` (`backend/donnees/publications` par défaut),
sauvegardé chaque nuit comme les attestations (voir `docs/sauvegarde.md`).
