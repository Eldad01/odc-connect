# E-mails de l'application

L'application envoie 8 sortes d'e-mails (contrat `ServiceEmail`). Avec Gmail configuré (`MAIL_USERNAME` rempli),
`ServiceEmailReel` les envoie vraiment. Sans Gmail, `ServiceEmailProvisoire` n'envoie rien : il écrit une ligne
dans les journaux.

## E-mails « nouvelle offre » et « rappel d'offre » : désactivés en v1 (lot 13)

Le prototype prévoit les notifications **dans l'application uniquement**. Tant que le réglage
`app.email.notifications-communaute` est faux (valeur par défaut, en développement comme en production) :

- l'e-mail « nouvelle offre » ne part pas ; la notification `NOUVELLE_OFFRE` est créée dans l'application comme avant ;
- l'e-mail de rappel ne part pas ; la notification `RAPPEL` est créée dans l'application comme avant (elle évite
  aussi les rappels en double) ;
- les **e-mails de compte** partent toujours : invitation, réinitialisation par l'admin, mot de passe oublié,
  résultat de vérification.

`EMAIL_NOTIFICATIONS_COMMUNAUTE=true` rend l'ancien comportement. Le contrat `ServiceEmail` ne change pas.

## Récupérer un lien en développement

Le backend de développement est lancé avec `docker compose up -d` (fichier `compose.yaml` à la racine).
Ce fichier donne `EMAIL_AFFICHER_LIENS=true` à l'API : la version provisoire écrit alors le lien complet.

    docker compose logs backend | Select-String "E-MAIL PROVISOIRE"

    [E-MAIL PROVISOIRE] Invitation pour a***@exemple.com : http://localhost:4200/activation?token=...

Copier le lien dans le navigateur pour activer le compte ou choisir un mot de passe.

- **Par défaut** (`app.email.afficher-liens=false`, par exemple avec `.\mvnw spring-boot:run` ou dans les tests),
  la ligne ne contient ni lien ni jeton :
  `[E-MAIL PROVISOIRE] Invitation pour a***@exemple.com (lien masque, voir app.email.afficher-liens)`.
  Pour l'activer en lançant avec `mvnw` : `$env:EMAIL_AFFICHER_LIENS="true"; .\mvnw spring-boot:run`.
- **L'adresse n'est jamais écrite en clair** : seulement la première lettre et le domaine (`a***@exemple.com`).
- `deploiement/compose.prod.yaml` est un fichier séparé, qui ne reprend rien de `compose.yaml` : la production
  n'hérite pas de ce réglage.

## Production

`deploiement/compose.prod.yaml` donne `APP_PRODUCTION=true`. L'API refuse alors de démarrer, avec un message clair :

- si Gmail n'est pas configuré (`MAIL_USERNAME` ou `MAIL_PASSWORD` vide) ;
- si `EMAIL_AFFICHER_LIENS` est vrai.

Voir `docs/deploiement.md`, section 3.

## Moment de l'envoi

Tous les e-mails partent **après la validation en base**, **en arrière-plan** (`ServiceEmailApresValidation`,
reçu par toute l'application à la place du service d'envoi) :

- toutes les données de l'e-mail (adresse, prénom, lien, titre de l'offre, formation…) sont lues **avant** la
  validation ; rien n'est chargé depuis la base après ;
- si l'action est annulée (erreur, importation interrompue…), **aucun e-mail** ne part ;
- la réponse HTTP n'attend pas les e-mails : une importation de 450 personnes répond tout de suite, les 450
  invitations partent ensuite ;
- une panne d'envoi après la validation est notée dans les journaux (type d'erreur seulement, sans adresse) et
  **n'annule jamais l'action** ;
- appelé hors transaction, un envoi part tout de suite, comme avant.

| E-mail | Déclenché par | Part |
|---|---|---|
| Invitation | Inscription d'un participant (`POST /participants`) | Après la validation de l'inscription |
| Invitation | Importation (`POST /participants/importation`) | Après la validation de **tout** l'import ; import annulé : aucun |
| Invitation | Renvoi (`POST /participants/{id}/invitation`) | Après la validation |
| Réinitialisation par l'admin | `POST /participants/{id}/reinitialisation-mot-de-passe` | Après la validation |
| Mot de passe oublié | `POST /auth/mot-de-passe-oublie` | Après la validation |
| Nouvelle offre (désactivé en v1) | Publication d'une offre | Après la validation de l'offre **et** des notifications créées |
| Rappel 24 h avant la date limite (désactivé en v1) | Tâche planifiée | Après la validation des notifications RAPPEL |
| Résultat de vérification | `PATCH /periodes/{id}/verification` | Après la validation de la décision |

Avec Gmail, `ServiceEmailReel` refait 3 essais en cas d'échec (30 secondes d'écart), puis abandonne en le notant
dans les journaux.

**Limite acceptée : rappel d'offre.** Le rappel est marqué « envoyé » (notification RAPPEL) dans la transaction de
la tâche. Si l'e-mail échoue ensuite (après les 3 essais), il n'est **pas renvoyé** au passage suivant de la tâche :
on préfère un rappel manqué à un rappel en double. La notification reste visible dans l'application.
