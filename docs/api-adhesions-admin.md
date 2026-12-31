# API des demandes d'adhésion et du tableau de bord admin

Ce document décrit les routes ajoutées au lot 10 (migration V16) : les demandes pour rejoindre un groupe et le
tableau de bord de l'administrateur (écran D12). Les signalements prioritaires et les nouveaux motifs sont décrits
dans [api-messagerie.md](api-messagerie.md), section 6.

Aucune réponse ne contient d'adresse e-mail. Les erreurs suivent le format commun (`ReponseErreur`).

| Route | Rôle |
|---|---|
| `GET /groupes/a-rejoindre` | PARTICIPANT (compte actif) |
| `POST /groupes/{id}/demandes` | PARTICIPANT (compte actif) |
| `GET /demandes-adhesion` | ADMIN |
| `PATCH /demandes-adhesion/{id}` | ADMIN |
| `GET /admin/tableau-de-bord` | ADMIN |

## 1. Demandes d'adhésion

Règles :
- Une seule demande `EN_ATTENTE` par personne et par groupe.
- Après un refus, la personne peut redemander **30 jours** après la date du refus.
- Accepter ajoute la personne au groupe avec le rôle `MEMBRE`. Cela ne crée **aucune formation validée** :
  seul un lien d'invitation le fait (voir [api-invitations.md](api-invitations.md)).
- Le demandeur reçoit une notification `ADHESION_ACCEPTEE` ou `ADHESION_REFUSEE` (avec le motif s'il y en a un),
  toujours envoyée, après la validation en base.

### GET /groupes/a-rejoindre

Les groupes dont je ne suis pas membre, par intitulé. Paramètres : `formation` (identifiant, facultatif),
`page`, `size` (20 par défaut, 100 au plus).

```json
{
  "content": [
    {
      "id": 4,
      "intitule": "Full Stack 2026",
      "formation": { "id": 3, "intitule": "Développement web" },
      "nombreMembres": 248,
      "demandeEnAttente": false
    }
  ],
  "totalElements": 1, "totalPages": 1, "number": 0, "size": 20
}
```

- `nombreMembres` ne compte que les comptes `ACTIF`.
- `demandeEnAttente` : vrai si j'ai déjà une demande en attente ; l'écran affiche alors « Demande envoyée »
  au lieu du bouton.
- Rien d'autre n'est renvoyé (ni description, ni liste des membres).

Erreur : **403** pour un administrateur.

### POST /groupes/{id}/demandes

Corps facultatif :

```json
{ "message": "Je fais partie de la promotion 2026." }
```

- `message` : 500 caractères au plus, enregistré sans les espaces autour ; vide devient `null`.
- Réponse : **201**, avec l'en-tête `Location: /demandes-adhesion/15`.

```json
{
  "id": 15,
  "demandeur": { "id": 7, "nom": "Traoré", "prenom": "Awa" },
  "groupe": { "id": 4, "intitule": "Full Stack 2026" },
  "formation": { "id": 3, "intitule": "Développement web" },
  "message": "Je fais partie de la promotion 2026.",
  "statut": "EN_ATTENTE",
  "dateDemande": "2026-12-30T10:00:00",
  "traitePar": null, "dateTraitement": null, "motifRefus": null
}
```

Erreurs :

| Code | Cas |
|---|---|
| 400 | message de plus de 500 caractères |
| 403 | appel par un administrateur |
| 404 | groupe inconnu |
| 409 | déjà membre (« Vous êtes déjà membre de ce groupe. ») ; demande déjà en attente ; refus il y a moins de 30 jours (« … vous pourrez en envoyer une nouvelle à partir du 29/01/2027. ») |

### GET /demandes-adhesion (ADMIN)

Paramètres : `statut` (`EN_ATTENTE`, `ACCEPTEE` ou `REFUSEE`, facultatif ; sans lui, toutes), `page`, `size`.

Ordre : les demandes en attente d'abord, de la plus ancienne à la plus récente, puis les demandes traitées.

Réponse : **200**, une page de demandes au format ci-dessus. Erreur : **403** pour un participant.

### PATCH /demandes-adhesion/{id} (ADMIN)

```json
{ "decision": "REFUSEE", "motif": "Ce groupe est réservé à la promotion 2026." }
```

- `decision` : `ACCEPTEE` ou `REFUSEE` (obligatoire).
- `motif` : facultatif, 500 caractères au plus, gardé seulement pour un refus.
- Réponse : **200**, la demande à jour (`statut`, `traitePar`, `dateTraitement`, `motifRefus`).
- Si la personne est déjà membre au moment de l'acceptation, elle n'est pas ajoutée une seconde fois.

Erreurs :

| Code | Cas |
|---|---|
| 400 | décision absente ou `EN_ATTENTE` ; motif trop long |
| 403 | appel par un participant |
| 404 | demande inconnue |
| 409 | demande déjà traitée ; acceptation d'un compte qui n'est plus `ACTIF` |

## 2. Tableau de bord : GET /admin/tableau-de-bord (ADMIN)

Une seule réponse, calculée en quatre requêtes (tous les compteurs en une seule). `GET /statistiques` ne change pas.

```json
{
  "demandesAdhesionEnAttente": 6,
  "signalementsATraiter": 3,
  "signalementsPrioritaires": 1,
  "membresActifs": 312,
  "membresEnLigne": 12,
  "membresInactifsSixMois": 41,
  "evenementsAVenirCeMois": 2,
  "demandesEnAttente": [
    { "id": 15, "demandeur": { "id": 7, "nom": "Traoré", "prenom": "Awa" },
      "groupe": { "id": 4, "intitule": "Full Stack 2026" },
      "formation": { "id": 3, "intitule": "Développement web" },
      "message": "Je fais partie de la promotion 2026.", "statut": "EN_ATTENTE",
      "dateDemande": "2026-12-28T09:00:00", "traitePar": null, "dateTraitement": null, "motifRefus": null }
  ],
  "derniersSignalements": [
    { "id": 8, "cible": "MESSAGE", "extraitMessage": "Texte du message signalé",
      "motif": "Insultes répétées", "categorie": "HARCELEMENT", "libelleCategorie": "Harcèlement",
      "prioritaire": true, "statut": "OUVERT", "dateSignalement": "2026-12-30T08:15:00" }
  ]
}
```

(Les signalements ont tous les champs décrits dans api-messagerie.md ; l'exemple en montre une partie.)

| Champ | Calcul |
|---|---|
| `demandesAdhesionEnAttente` | demandes `EN_ATTENTE` |
| `signalementsATraiter` | signalements `OUVERT` ; `signalementsPrioritaires` : ceux qui sont prioritaires |
| `membresActifs` | comptes `ACTIF` (participants et administrateurs, comme l'annuaire) |
| `membresEnLigne` | comptes `ACTIF` actifs depuis moins de 2 minutes |
| `membresInactifsSixMois` | comptes `ACTIF` sans activité depuis plus de 6 mois (jamais actifs : créés il y a plus de 6 mois) |
| `evenementsAVenirCeMois` | événements pas encore terminés qui commencent avant la fin du mois en cours (un événement en cours compte, comme dans « À venir ») |
| `demandesEnAttente` | les 4 plus anciennes demandes en attente |
| `derniersSignalements` | les 2 signalements ouverts les plus récents, avec l'extrait du message et le motif |

Erreurs : **401** sans jeton ; **403** pour un participant.
