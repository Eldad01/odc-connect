# Journal des actions des administrateurs

Le prototype annonce « les actions sensibles sont tracées ». Chaque action d'écriture
faite par un compte **ADMIN** laisse une ligne dans la table `journal_admin` (migration V18).

## Règles

- **Une action réussie = une trace.** La trace est écrite dans la même transaction que l'action :
  si l'action est refusée (400, 403, 404, 409…) ou annulée, il n'y a aucune trace.
- **Une action = une seule trace.** Un signalement traité avec suppression du message donne
  `SIGNALEMENT_TRAITE` (avec `supprimerMessage: true`), pas en plus `MESSAGE_SUPPRIME`.
- **Seuls les administrateurs sont tracés.** Sans administrateur connecté (tâche planifiée,
  expiration automatique d'une offre, auteur ou modérateur qui supprime son propre contenu…),
  rien n'est écrit, et l'action fonctionne exactement comme avant.
- **Aucune donnée personnelle** dans `detail` : ni e-mail, ni téléphone, ni contenu de message,
  ni motif libre, ni jeton. Le service refuse tout texte : seuls les nombres, les booléens et les
  codes (énumérations) sont acceptés.
- **Compte supprimé :** la trace reste (`admin_id` passe à vide) et s'affiche « Compte supprimé ».
- **Conservation : 12 mois.** Une tâche planifiée efface chaque nuit (3 h 30) les traces plus anciennes
  (`app.journal.effacement-planifie`, désactivée dans les tests).
- Aucune route ne permet de modifier ou de supprimer une trace.

## Actions tracées

| Route | Action | Cible | Détail |
|---|---|---|---|
| POST /participants | PARTICIPANT_INSCRIT | UTILISATEUR | formationId, compteCree |
| POST /participants/importation | PARTICIPANTS_IMPORTES | IMPORTATION (sans id) | inscrits, parcoursAjoutes, rejetes |
| (importation arrêtée par une erreur) | PARTICIPANTS_IMPORT_ANNULE | IMPORTATION | lignesTraitees, rejetes |
| PATCH /participants/{id}/statut | COMPTE_SUSPENDU ou COMPTE_REACTIVE | UTILISATEUR | – |
| POST /participants/{id}/reinitialisation-mot-de-passe | MOT_DE_PASSE_REINITIALISE | UTILISATEUR | – |
| POST /participants/{id}/invitation | INVITATION_RENVOYEE | UTILISATEUR | – |
| PATCH /periodes/{id}/verification | PERIODE_VALIDEE ou PERIODE_REFUSEE | PERIODE | – |
| POST, PUT, DELETE /formations | FORMATION_CREEE, _MODIFIEE, _SUPPRIMEE | FORMATION | – |
| POST /offres | OFFRE_PUBLIEE | OFFRE | formations (nombre), pdf |
| PUT et PATCH /offres/{id} | OFFRE_MODIFIEE | OFFRE | – |
| PATCH /offres/{id}/cloture | OFFRE_CLOTUREE | OFFRE | – |
| DELETE /offres/{id} | OFFRE_SUPPRIMEE | OFFRE | – |
| POST, PUT, DELETE /groupes | GROUPE_CREE, _MODIFIE, _SUPPRIME | GROUPE | – |
| POST /groupes/{id}/membres | MEMBRE_AJOUTE | UTILISATEUR | groupeId, role |
| PATCH /groupes/{id}/membres/{u} | ROLE_MODIFIE | UTILISATEUR | groupeId, role |
| DELETE /groupes/{id}/membres/{u} | MEMBRE_RETIRE | UTILISATEUR | groupeId |
| POST, PUT /evenements | EVENEMENT_CREE, _MODIFIE | EVENEMENT | – |
| DELETE /evenements/{id} | EVENEMENT_SUPPRIME | EVENEMENT | inscrits |
| POST /invitations/liens | LIEN_CREE | LIEN_INVITATION | groupeId, type, utilisationsMax, dureeJours, emailImpose |
| POST /invitations/liens/{id}/revocation | LIEN_REVOQUE | LIEN_INVITATION | – |
| PATCH /signalements/{id} | SIGNALEMENT_TRAITE | SIGNALEMENT | supprimerMessage |
| PATCH /demandes-adhesion/{id} | ADHESION_ACCEPTEE ou ADHESION_REFUSEE | DEMANDE_ADHESION | groupeId |
| DELETE /messagerie/messages/{id} | MESSAGE_SUPPRIME | MESSAGE | – |
| DELETE /publications/{id} (contenu d'un autre) | PUBLICATION_SUPPRIMEE | PUBLICATION | – |
| DELETE /commentaires/{id} (contenu d'un autre) | COMMENTAIRE_SUPPRIME | COMMENTAIRE | – |
| POST, PUT, DELETE /publications/categories | CATEGORIE_CREEE, _MODIFIEE, _SUPPRIMEE | CATEGORIE_PUBLICATION | – |
| DELETE /groupes/{id}/classroom | PARCOURS_SUPPRIME | GROUPE | fichiers (nombre) |

Non tracés : l'épinglage d'un message, le PDF d'une offre, les autres écritures du Classroom
(contenu pédagogique courant), et toutes les actions des participants.

**Importation.** Elle se fait en une seule transaction. Réussie : une trace `PARTICIPANTS_IMPORTES`.
Arrêtée par une erreur inattendue : tout est annulé (aucun compte n'est gardé) et une trace
`PARTICIPANTS_IMPORT_ANNULE` est écrite à part, avec le nombre de lignes traitées avant l'arrêt et le
nombre de lignes rejetées. Un fichier refusé d'avance (vide, trop gros, mauvais en-tête : 400) ne laisse rien.

## Lecture

`GET /admin/journal` — **ADMIN** (403 pour un participant, 401 sans jeton). La plus récente d'abord, paginée
(20 par défaut, 100 au maximum).

| Paramètre | Exemple | Rôle |
|---|---|---|
| admin | 12 | identifiant de l'administrateur |
| action | OFFRE_CLOTUREE | une action du tableau |
| typeCible | GROUPE | un type de cible |
| du, au | 2026-12-01, 2026-12-31 | dates comprises (le jour `au` est inclus) |
| page, size | 0, 20 | pagination |

```json
{
  "content": [
    {
      "id": 341,
      "admin": { "id": 12, "nom": "Ouédraogo", "prenom": "Issa" },
      "nomAdmin": "Issa Ouédraogo",
      "action": "ROLE_MODIFIE",
      "typeCible": "UTILISATEUR",
      "cibleId": 57,
      "date": "2026-12-30T16:42:10",
      "detail": { "groupeId": 4, "role": "MODERATEUR" }
    },
    {
      "id": 298,
      "admin": null,
      "nomAdmin": "Compte supprimé",
      "action": "OFFRE_PUBLIEE",
      "typeCible": "OFFRE",
      "cibleId": 88,
      "date": "2026-12-02T09:15:00",
      "detail": { "formations": 2, "pdf": true }
    }
  ],
  "totalElements": 2, "totalPages": 1, "number": 0, "size": 20
}
```

`cibleId` n'a pas de clé étrangère : la cible a pu être supprimée depuis (par exemple après `OFFRE_SUPPRIMEE`).
