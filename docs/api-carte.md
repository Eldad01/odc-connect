# API de la carte des membres (partage de position)

Lot 12 : carte conforme au prototype (D01 encadré carte, D05, M05, D15, M14). Toutes les routes demandent d'être connecté avec un compte **ACTIF** (ADMIN ou PARTICIPANT ; **401** sans jeton, **403** si le compte n'est pas actif).

## Règles

- **Désactivé par défaut.** Sans partage, le membre est en **mode fantôme** : personne ne voit sa position. C'est le cas de tout nouveau compte et, depuis la migration V20, de tous les comptes existants (leurs anciens partages ont été supprimés exprès). Chacun active ou désactive le partage lui-même.
- **Désactiver efface la position.** Seule la dernière position est gardée : aucun historique.
- **Position arrondie par le serveur.** Dès réception, la position est ramenée sur une grille dont le pas dépend du niveau choisi. La position exacte n'est **jamais** enregistrée en base, ni écrite dans les journaux. La précision en mètres envoyée par l'appareil n'est pas gardée non plus.
- **Visibilité** : `TOUS` (par défaut, tout membre connecté), `CONTACTS` (les personnes avec qui j'ai une conversation privée) ou `CHOISIS` (des membres choisis). L'administrateur n'a **aucun droit particulier** : il ne voit que ce qu'un membre verrait.
- **Pas de durée** : un partage reste actif jusqu'à ce qu'on le désactive.
- **Jamais de date exacte ni d'adresse e-mail** dans ce que voient les autres.

## Niveaux de précision

| Niveau | Pas de la grille | Environ | Zoom maximal conseillé | Zone affichée |
|---|---|---|---|---|
| `QUARTIER` | 0,01° | 1 km | 14 | « ville, pays » du profil |
| `VILLE` (défaut) | 0,1° | 11 km | 11 | « ville, pays » du profil |
| `PAYS` | 1° | 110 km | 6 | le pays du profil |
| `CONTINENT` | 10° | 1 100 km | 3 | le continent (d'après le point arrondi) |

- **Zone** (`zone`) : au niveau `PAYS` ou `CONTINENT`, la ville du profil n'apparaît **jamais**, nulle part (carte, « Près de vous », « Ma zone », réglages). S'il manque la ville ou le pays, seule la partie connue est affichée ; `null` si rien n'est connu. Le continent est calculé approximativement d'après le point arrondi (Afrique, Europe, Asie, Amérique du Nord, Amérique du Sud, Océanie, Antarctique).
- **Le frontend doit aussi arrondir avant d'envoyer.** Le serveur arrondit de toute façon, mais un arrondi côté navigateur évite que la position exacte voyage sur le réseau :

  ```ts
  const PAS = { QUARTIER: 0.01, VILLE: 0.1, PAYS: 1, CONTINENT: 10 } as const;
  const arrondir = (valeur: number, niveau: keyof typeof PAS) =>
    Math.round(valeur / PAS[niveau]) * PAS[niveau];
  ```

- **Zoom** : le frontend limite le zoom de la carte au niveau de chaque membre (colonne « zoom maximal conseillé »), pour ne pas laisser croire à une précision qui n'existe pas.
- **Changer de niveau** : vers un niveau **moins précis**, la position déjà enregistrée est ré-arrondie tout de suite. Vers un niveau **plus précis**, elle est **effacée** (sa précision est déjà perdue) : le membre disparaît de la carte jusqu'au prochain envoi de sa position (environ une minute).

## Réglages (D15, M14)

### GET /positions/reglages

```json
{
  "active": true,
  "niveau": "VILLE",
  "visibilite": "TOUS",
  "destinataires": [],
  "ceQueVoientLesAutres": { "niveau": "VILLE", "zone": "Ouagadougou, Burkina Faso" }
}
```

Partage désactivé : `"active": false`, `"visibilite": null`, `"destinataires": []`. Le niveau est gardé même partage désactivé.

### PATCH /positions/reglages

Seuls les champs envoyés changent.

```json
{ "active": true, "niveau": "QUARTIER" }
```

```json
{ "visibilite": "CHOISIS", "destinataires": [9, 14] }
```

| Champ | Effet |
|---|---|
| `active: true` | active le partage (visibilité `TOUS` si rien d'autre n'est précisé) |
| `active: false` | désactive le partage et **efface la position** |
| `niveau` | `QUARTIER`, `VILLE`, `PAYS` ou `CONTINENT` ; ré-arrondit ou efface la position (voir plus haut) |
| `visibilite` | `TOUS`, `CONTACTS` ou `CHOISIS` ; demande un partage actif (ou `active: true` dans la même requête) |
| `destinataires` | identifiants de membres actifs, autres que moi ; obligatoire et seulement avec `CHOISIS` |

Réponse **200** : les réglages (même forme que `GET`).

| Code | Cas |
|---|---|
| 400 | `CHOISIS` sans destinataire ; destinataires avec une autre visibilité ; moi parmi les destinataires ; `active: false` avec une visibilité ou des destinataires ; niveau inconnu |
| 404 | un destinataire inconnu ou non actif |
| 409 | visibilité ou destinataires demandés sans partage actif : « Aucun partage de position actif : activez d'abord le partage. » |

## Ma position

### POST /positions/moi/coordonnees

Le frontend envoie la position **environ chaque minute, tant que la page de la carte est ouverte** (et l'onglet visible), déjà arrondie.

```json
{ "latitude": 12.4, "longitude": -1.5 }
```

- `latitude` de -90 à 90, `longitude` de -180 à 180 ; `precisionMetres` est encore accepté mais n'est pas gardé.
- Réponse **200** : mon partage (format de `GET /positions/moi`), avec le point arrondi.
- **409** si le partage n'est pas actif ; **400** si les coordonnées manquent ou sont hors limites.

### GET /positions/moi

```json
{
  "actif": true, "visibilite": "TOUS", "destinataires": [],
  "dateDebut": "2026-12-31T09:00:00", "dateFin": null,
  "latitude": 12.4, "longitude": -1.5, "precisionMetres": null,
  "datePosition": "2026-12-31T10:02:00",
  "niveau": "VILLE", "zone": "Ouagadougou, Burkina Faso"
}
```

Mode fantôme : `"actif": false`, et `latitude`, `longitude`, `datePosition`… valent `null` ; `niveau` et `zone` restent remplis. `dateFin` et `precisionMetres` valent toujours `null` depuis le lot 12. `datePosition` n'est renvoyée qu'à moi.

### PUT /positions/moi (compatibilité)

Toujours accepté : `{ "visibilite": "CONTACTS" }`. Les anciens champs `duree` et `confirmeTous` sont **acceptés mais ignorés**. Préférer `PATCH /positions/reglages`.

### DELETE /positions/moi

Désactive le partage et efface la position ; **204**, même sans partage.

## La carte : GET /positions

```
GET /positions?filtre=TOUS&groupe=4&page=0&size=100
```

| Paramètre | Valeurs |
|---|---|
| `filtre` | `TOUS` (défaut) ; `EN_LIGNE` : actifs dans les 2 dernières minutes ; `MA_FORMATION` : au moins une formation validée en commun avec moi ; `MA_VILLE` : même ville et même pays que mon profil (liste vide si mon profil n'a pas de ville) |
| `groupe` | facultatif : seulement les membres de ce groupe (la carte du téléphone est celle d'un groupe) ; **404** si je ne suis pas membre du groupe (l'administrateur voit tous les groupes) |
| `page`, `size` | pagination, 20 par défaut, 100 au plus |

Seuls apparaissent les comptes **ACTIF** qui partagent, avec une position connue, que la visibilité m'autorise à voir. Ma propre position n'est pas dans la liste. Tri : nom, puis prénom.

« Ma ville » ne montre que les membres dont le niveau montre la ville (`QUARTIER` ou `VILLE`) : un membre au niveau `PAYS` n'y apparaît pas, même s'il habite ma ville.

Réponse **200** (page) :

```json
{
  "content": [
    {
      "id": 9, "nom": "Sawadogo", "prenom": "Ben",
      "latitude": 12.4, "longitude": -1.5,
      "niveau": "VILLE", "zone": "Ouagadougou, Burkina Faso",
      "enLigne": true,
      "depuis": { "valeur": 3, "unite": "MINUTES" }
    },
    {
      "id": 14, "nom": "Kaboré", "prenom": "Kadi",
      "latitude": 10.0, "longitude": 0.0,
      "niveau": "CONTINENT", "zone": "Afrique",
      "enLigne": false,
      "depuis": { "valeur": 2, "unite": "HEURES" }
    }
  ],
  "totalElements": 2, "size": 100, "number": 0
}
```

- `depuis` : l'âge de la position, arrondi vers le bas (`MINUTES` sous 1 heure, `HEURES` sous 24 heures, puis `JOURS`) ; `{ "valeur": 0, "unite": "MINUTES" }` = « à l'instant ». Remplace `datePosition` : aucune date exacte n'est renvoyée.
- `datePosition` et `precisionMetres` ne sont plus dans cette réponse (changement du lot 12).

### Appel toutes les 5 secondes : ETag et 304

La réponse porte un en-tête `ETag`. Le frontend le garde et le renvoie dans `If-None-Match` : si rien n'a changé, la réponse est **304** (corps vide), **sans aucune requête à la base**. Comme pour la messagerie, le `HttpClient` d'Angular traite le 304 comme une erreur : l'intercepter et le considérer comme « rien de nouveau ».

L'ETag contient : un identifiant de l'instance de l'API (tiré au démarrage), une version de la carte, la minute en cours, l'identifiant de l'utilisateur, les filtres et la page. Un ETag d'un autre utilisateur, d'une autre page ou d'avant un redémarrage n'est jamais reconnu.

La version augmente, après la validation en base, quand :
- un partage est activé, désactivé, ou sa visibilité ou ses destinataires changent ;
- un niveau de précision change, ou un point arrondi change (une position renvoyée au même point arrondi ne change rien) ;
- un compte change (statut, par exemple une suspension ; ville, pays) ;
- mes contacts changent (conversation privée créée, demande de contact) ;
- les membres d'un groupe changent (ajout, retrait, rôle) ;
- une formation validée est ajoutée ou retirée.

**« En ligne » et « depuis » peuvent avoir jusqu'à une minute de retard** : la dernière activité est enregistrée par une requête groupée qui ne change pas la version ; seule la minute dans l'ETag les met à jour.

**Limite connue** : la version est gardée en mémoire, dans une instance de l'API. Avec plusieurs instances, il faudrait un stockage partagé (par exemple Redis).

**Onglet caché** : comme pour la messagerie, le frontend arrête d'interroger la carte quand `document.visibilityState` vaut `hidden`, et n'envoie plus sa position.

## Près de vous (D05) : GET /positions/pres-de-moi?limite=5

Les membres les plus proches parmi ceux que je peux voir sur la carte (`limite` de 1 à 20, 5 par défaut ; **400** sinon).

| Proximité | Règle |
|---|---|
| `MEME_VILLE` | même ville et même pays dans le profil (le membre doit être au niveau `QUARTIER` ou `VILLE`), **ou** 20 km au plus |
| `MEME_REGION` | 150 km au plus |
| `MEME_PAYS` | même pays dans le profil (le membre ne doit pas être au niveau `CONTINENT`) |

- La **distance** ne compte que si je partage ma position et si nous sommes tous les deux au niveau `QUARTIER` ou `VILLE`. Sinon, seul le profil compte.
- Les membres plus loin ne sont pas renvoyés.
- Tri : proximité, puis distance, puis nom.
- La distance n'est **jamais** renvoyée, ni la position.

```json
[
  { "id": 9, "nom": "Sawadogo", "prenom": "Ben", "niveau": "VILLE",
    "zone": "Ouagadougou, Burkina Faso", "proximite": "MEME_VILLE", "enLigne": true },
  { "id": 21, "nom": "Zongo", "prenom": "Issa", "niveau": "PAYS",
    "zone": "Burkina Faso", "proximite": "MEME_PAYS", "enLigne": false }
]
```

## Ma zone (encadré de l'accueil D01) : GET /positions/ma-zone

```json
{ "zone": "Ouagadougou, Burkina Faso", "nombre": 12, "partageActif": true }
```

- `zone` : ma zone selon **mon** niveau (comme ci-dessus) ; `null` si rien n'est connu.
- `nombre` : les membres que je vois sur la carte dans ma zone : `MEME_VILLE` aux niveaux `QUARTIER` et `VILLE` ; `MEME_VILLE`, `MEME_REGION` ou `MEME_PAYS` au niveau `PAYS` ; le même continent au niveau `CONTINENT`. 0 si `zone` vaut `null`.
- `partageActif` : pour afficher « Partager ma position » ou non.

## Ce qui ne change pas

- L'étape « Explorer la carte » de la checklist d'accueil (`PUT /accueil/carte-visitee`).

La tâche planifiée qui supprimait les partages expirés a été retirée au lot 13 : depuis le lot 12, un partage n'expire
plus (`dateFin` vaut toujours `null`).
