# Ce que le backend garde en dehors du prototype (lot 13)

Le prototype (39 écrans) décrit la v1. Le backend contient aussi des fonctions que le prototype n'utilise pas.
Elles sont soit **désactivées** (le prototype les contredit, « en v1 » ou « plus tard »), soit **gardées** (absentes du
prototype, mais sans contradiction). Rien n'est supprimé de la base.

## Désactivé par un réglage (faux par défaut, en développement comme en production)

| Fonction | Réglage (variable) | Quand il est faux |
|---|---|---|
| Conversations de groupe de la messagerie (une par formation), épinglage | `app.messagerie.groupes-actives` (`MESSAGERIE_GROUPES_ACTIVES`) | Aucun groupe créé (démarrage, nouvelle formation) ; les groupes déjà en base sont absents de la liste, des non-lus, de l'état et de « tout lire » ; leurs messages, la lecture et l'épinglage répondent **404**. La messagerie privée ne change pas. |
| E-mails « nouvelle offre » et « rappel d'offre » | `app.email.notifications-communaute` (`EMAIL_NOTIFICATIONS_COMMUNAUTE`) | Aucun de ces deux e-mails ne part ; les notifications `NOUVELLE_OFFRE` et `RAPPEL` sont créées dans l'application comme avant. Les e-mails de compte (invitation, activation, mot de passe, résultat de vérification) partent toujours. |

Ne pas confondre : les **groupes-promotions** (lot 1 : fil, Classroom, événements, médias) restent actifs. Seules les
**conversations** de groupe de la messagerie sont désactivées.

**Ancienne notification vers une conversation de groupe.** Une notification créée avant la désactivation peut
pointer vers une conversation de groupe (`conversationId`). L'ouvrir donne **404** tant que les groupes sont
désactivés : le frontend affiche alors « Conversation indisponible ».

## Hors prototype, gardé

| Fonction | Routes |
|---|---|
| Favoris d'offres | `GET /moi/favoris`, `POST` et `DELETE /moi/favoris/{offreId}` |
| Suivi des candidatures | `GET /moi/candidatures`, `POST` et `DELETE /moi/candidatures/{offreId}` |
| Demandes de contact | `POST`, `GET /messagerie/demandes`, `PATCH /messagerie/demandes/{id}` |
| Visibilité de la position (CONTACTS, CHOISIS) | `PATCH /positions/reglages` (`visibilite`, `destinataires`), `PUT /positions/moi` |
| Réglage des confirmations de lecture | `GET`, `PATCH /messagerie/parametres` |
| Anciennes routes de notifications, **remplacées par `/notifications`** | `GET /moi/notifications`, `GET` et `PATCH /moi/parametres-notification` (remplacées par `GET /notifications` et `/notifications/preferences`) |

## Retiré

- La tâche planifiée qui supprimait les partages de position expirés (sans effet depuis le lot 12 : un partage
  n'expire plus). La colonne `date_fin` reste.
