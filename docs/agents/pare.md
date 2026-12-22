# Fiche de tâches : Paré

**Partie :** notifications, e-mails, favoris, candidatures, tâches planifiées et sauvegarde (US 05, US 08, US 11).
**Branche :** à créer : `Pare`.
**État au 17/12/2026 :** aucune branche sur GitHub. Les tables `notification`, `parametres_notification` et `favori`, leurs entités et leurs dépôts existent déjà (socle). La table `candidature` arrive avec la **migration V2**. `@EnableAsync` et `@EnableScheduling` sont déjà activés (`ConfigurationTaches`).

Si ce n'est pas fait, suis le guide « ODC Connect : démarrer sur le projet », puis crée ta branche :
```powershell
git switch develop
git pull origin develop
git switch -c Pare
git push -u origin Pare
```

Lis ensuite `AGENTS.md` à la racine du dépôt : ses règles s'appliquent à toutes les tâches.

---

## Message de départ à donner à ton IA

> Tu travailles sur le projet ODC CONNECT (API Spring Boot). Lis `AGENTS.md` à la racine, puis `docs/agents/pare.md`. Réalise uniquement la **tâche N** de cette fiche, en respectant les règles d'`AGENTS.md` et les exigences recopiées du cahier des charges. Inspire-toi du module Formations pour le style du code. Écris les tests demandés, vérifie que `.\mvnw verify` réussit, puis explique-moi simplement chaque fichier créé ou modifié.

(Remplace N par le numéro de la tâche.)

---

## Ajouts autorisés (et seulement ceux-là)

- `pom.xml` : `spring-boot-starter-mail` et `spring-boot-starter-thymeleaf` (versions gérées par Spring Boot, ne pas en mettre).
- `application.properties` (envoi par Gmail) :
  ```properties
  spring.mail.host=${MAIL_HOST:smtp.gmail.com}
  spring.mail.port=${MAIL_PORT:587}
  spring.mail.username=${MAIL_USERNAME:}
  spring.mail.password=${MAIL_PASSWORD:}
  spring.mail.properties.mail.smtp.auth=true
  spring.mail.properties.mail.smtp.starttls.enable=true
  ```
- `.env.example` :
  ```properties
  MAIL_USERNAME=
  MAIL_PASSWORD=
  ```
  (`MAIL_PASSWORD` = **mot de passe d'application** Google de 16 caractères, jamais le mot de passe du compte.)
- Contrat `ServiceEmail` : ajout d'**une seule** méthode, `reponseVerification(Utilisateur participant, PeriodeParcours periode)` (après V2), utilisée par Jean-Jacques. Les autres méthodes ne changent pas.
- Nouveaux dossiers : `src/main/resources/templates/emails/` (modèles), `scripts/` et `docs/sauvegarde.md` (sauvegarde).

---

## Tâches (une tâche = une pull request, dans cet ordre)

Les tâches 1 à 4 peuvent commencer tout de suite. Les tâches 5 et 6 attendent la **migration V2** (parcours, candidature) : attends qu'elle soit fusionnée dans `develop`, puis `git pull origin develop`.

### Tâche 1 : version réelle de `ServiceEmail` (Gmail)

- Implémentation de l'interface `ServiceEmail` avec Spring Mail (`JavaMailSender`), **en arrière-plan** (`@Async`) : l'utilisateur n'attend jamais l'envoi.
- **3 nouvelles tentatives à 30 secondes d'intervalle** en cas d'échec ; après le dernier échec, une erreur claire dans les journaux (sans le contenu de l'e-mail ni le lien).
- Modèles **Thymeleaf** en HTML simple, en français, lisibles sur smartphone : invitation, réinitialisation par l'administrateur, mot de passe oublié, nouvelle offre, rappel. Chaque notification d'offre contient le **titre de l'offre** et un **lien direct** vers sa page (`<app.frontend.url>/offres/{id}`).
- Si `MAIL_USERNAME` est vide (poste d'un membre sans compte Gmail configuré), c'est `ServiceEmailProvisoire` qui reste utilisé (par exemple avec `@ConditionalOnProperty`) : l'application démarre et les e-mails sont seulement écrits dans les journaux.
- L'adresse Gmail officielle d'envoi sera fournie plus tard par l'administrateur de l'ODC. Pour tes essais, mets une adresse Gmail de test et son mot de passe d'application dans **ton** `.env` (jamais dans Git).
- Limite de Gmail : 500 destinataires par jour pour un compte gratuit. Une erreur de quota doit être signalée clairement dans les journaux.
- Tests : avec un `JavaMailSender` simulé (Mockito), vérifier le destinataire, le sujet, le lien, et les 3 tentatives.

### Tâche 2 : notification des nouvelles offres (US 05)

- Écoute de `OffrePublieeEvenement` **après la validation de la transaction** (`@TransactionalEventListener(phase = AFTER_COMMIT)`) et **en arrière-plan** (`@Async`).
- Destinataires : participants **ACTIFS** dont une formation correspond à l'offre et dont les **notifications sont activées** (`parametres_notification.notifications_actives`). Avant la V2 : formation du compte ; après la V2 : formation dont le parcours a **au moins une période VALIDE** (RG 07, RG 14).
- Enregistrement dans `notification` (type NOUVELLE_OFFRE) : la contrainte unique empêche un double envoi.
- Envoi en **5 minutes au maximum** après la publication. Pas de requête dans une boucle : charger les destinataires en une requête.
- Tests : tes tests publient eux-mêmes l'événement ; vérifier qu'un participant sans notifications, suspendu ou d'une autre formation ne reçoit rien.

### Tâche 3 : notifications et paramètres du participant (US 05)

- `GET /moi/notifications` : historique paginé des notifications du participant connecté (titre de l'offre, type, date, lien), la plus récente d'abord.
- `GET /moi/parametres-notification` et `PATCH /moi/parametres-notification` : **deux réglages séparés**, notifications des nouvelles offres et rappels (point I 4).
- Tests d'intégration.

### Tâche 4 : favoris (US 08) et tâches planifiées

- `GET /moi/favoris` (paginé), `POST /moi/favoris/{offreId}` (ajout en un clic, 409 si déjà présent), `DELETE /moi/favoris/{offreId}`. Une offre clôturée ou expirée reste dans la liste avec son statut (« Clôturée » ou « Expirée »). Favoris visibles par leur **propriétaire seulement** (RG 11).
- Tâches `@Scheduled` dans le paquet `planificateur` :
  - **Rappels** toutes les 15 minutes : offres encore ouvertes dont la date limite tombe dans les 24 heures, pour les participants qui ont activé les rappels, si l'offre cible une de leurs formations **ou** est dans leurs favoris (RG 08, RG 11). Jamais après l'expiration. Pas de doublon (type RAPPEL dans `notification`).
  - **Expiration** toutes les 15 minutes : passage au statut EXPIREE des offres actives dont la date limite est dépassée (RG 06), en une seule requête `UPDATE`.
  - **Nettoyage** une fois par jour : suppression des jetons expirés ou déjà utilisés.
- Tests de chaque tâche planifiée en appelant directement sa méthode (sans attendre l'horloge).

### Tâche 5 : suivi des candidatures (US 11, après V2)

- `GET /moi/candidatures` : offres notées « J'ai candidaté », avec la date de la candidature et le **statut actuel** de l'offre.
- `POST /moi/candidatures/{offreId}` : **une seule candidature par offre** (409 sinon, RG 16) ; `DELETE /moi/candidatures/{offreId}` : annuler.
- Le nombre de candidatures par offre doit pouvoir être compté par une requête du dépôt (utilisée par les statistiques d'Eldad).
- Notifications et rappels : passage aux formations validées (parcours avec au moins une période VALIDE) si ce n'est pas déjà fait.
- Tests d'intégration, dont le doublon.

### Tâche 6 : e-mail du résultat de la vérification (après V2)

- Ajout de `reponseVerification(Utilisateur participant, PeriodeParcours periode)` au contrat `ServiceEmail`, à sa version provisoire et à ta version réelle, avec son modèle Thymeleaf : formation et dates de la période, validée ou refusée avec le motif.
- Préviens Jean-Jacques quand c'est fusionné : il l'utilise.

### Tâche 7 : sauvegarde de la base

- Script `scripts/sauvegarde.sh` : `pg_dump` de la base du conteneur (via `docker compose exec`), fichier daté et compressé, **conservé 7 jours** (les plus anciens sont supprimés). Aucun mot de passe écrit dans le script : il lit les variables du `.env`.
- Script `scripts/restauration.sh` : recharge une sauvegarde dans une base vide.
- `docs/sauvegarde.md` : comment lancer chaque script, comment le planifier une fois par jour sur le serveur, et le compte rendu d'une **restauration testée** (objectif : moins de 4 heures).

---

## Extraits du cahier des charges v2.1

**US 05 : Notifications relatives aux opportunités** (Participant, DOIT)
En tant que participant de l'ODC, je veux être prévenu des nouvelles offres de mes formations et recevoir un rappel avant leur date limite, afin de rester informé et de candidater dans les délais.
1. Une nouvelle offre qui correspond à une formation validée du participant doit lui être notifiée en cinq minutes au maximum après sa publication, sous réserve de la disponibilité du service d'envoi.
2. Un rappel doit être envoyé 24 heures avant la date limite d'une offre encore ouverte, si le participant a activé les rappels. Aucun rappel ne doit partir après l'expiration.
3. Le participant doit pouvoir activer ou désactiver les notifications depuis ses paramètres.
4. Chaque notification doit contenir le titre de l'offre et un lien direct vers sa page de détails.
Test : étant donné une offre ouverte dont la date limite est dans 24 heures et un participant de la formation ciblée qui a activé les rappels, quand l'échéance est atteinte, alors il reçoit un rappel avec le titre de l'offre et le lien vers sa page de détails.

**US 08 : Offres favorites** (Participant, PEUT)
1. Chaque offre doit présenter un bouton qui l'ajoute aux favoris ou l'en retire en un clic.
2. La liste « Mes favoris » doit afficher les offres avec leur date limite ; une offre clôturée ou expirée y reste, avec la mention « Clôturée » ou « Expirée ».
3. Le participant doit recevoir le rappel de l'US 05 pour chaque offre favorite, même si elle cible une autre formation que la sienne.
4. Les favoris d'un participant ne doivent être visibles que par lui.

**US 11 : Suivi des candidatures** (Participant, PEUT)
1. La page de détails d'une offre doit proposer un bouton « J'ai candidaté » ; la candidature elle-même reste faite hors de la plateforme, par le lien ou l'adresse e-mail de l'offre.
2. Le participant ne peut noter qu'une seule candidature par offre, et peut l'annuler.
3. La page « Mes candidatures » doit lister les offres notées, avec la date de la candidature et le statut actuel de l'offre.

**Règles de gestion**
- RG 06 : une offre clôturée ou expirée n'est jamais présentée comme ouverte aux candidatures.
- RG 07 : une notification de nouvelle offre n'est envoyée qu'aux participants dont une formation validée correspond à l'offre.
- RG 08 : le rappel est envoyé 24 heures avant la date limite, uniquement si le participant a activé les rappels, et jamais après l'expiration.
- RG 11 : les favoris d'un participant lui sont personnels ; une offre favorite déclenche le rappel de l'US 05.
- RG 14 : seules les formations validées comptent pour le filtre, les notifications et les statistiques.
- RG 16 : un participant ne peut noter qu'une candidature par offre ; la candidature elle-même se fait hors de la plateforme.

**Endpoints (section 3.5, PARTICIPANT)**
- Notifications : `GET /moi/notifications` ; `GET` et `PATCH /moi/parametres-notification`.
- Favoris : `GET /moi/favoris` ; `POST` et `DELETE /moi/favoris/{offreId}`.
- Candidatures : `GET /moi/candidatures` ; `POST` et `DELETE /moi/candidatures/{offreId}`.

**Traitements automatiques (section 3.6)**
- Envoi des e-mails : en arrière-plan, sans faire attendre l'utilisateur ; trois nouvelles tentatives à 30 secondes d'intervalle en cas d'échec.
- Nouvelle offre : à la publication, les participants actifs ayant une formation validée parmi celles ciblées qui ont activé les notifications sont prévenus en cinq minutes au maximum.
- Rappels : toutes les 15 minutes, rappel des offres actives dont la date limite tombe dans les 24 heures (formation validée ciblée ou offre favorite).
- Expiration : toutes les 15 minutes, passage au statut « Expirée » des offres dont la date limite est dépassée.
- Nettoyage : une fois par jour, suppression des jetons expirés ou déjà utilisés.

**Disponibilité (section 4.3)** : sauvegarde quotidienne de la base et des attestations, conservée 7 jours ; restauration testée avant la mise en production, en moins de 4 heures. Le délai des notifications s'applique sous réserve de la disponibilité du service d'envoi.

**Tables**
- `notification` (V1) : `participant_id`, `offre_id`, `type` (NOUVELLE_OFFRE, RAPPEL), `date_envoi` ; unique sur (participant, offre, type).
- `parametres_notification` (V1) : `participant_id`, `notifications_actives`, `rappels_actifs`.
- `favori` (V1) : `participant_id`, `offre_id`, `date_ajout`.
- `candidature` (V2) : participant, offre, date ; une seule par offre et par participant.

---

## Avec les autres

- Barry émet `OffrePublieeEvenement` à la publication d'une offre ; toi, tu l'écoutes.
- Isabelle et Jean-Jacques utilisent ton `ServiceEmail` (activation, mot de passe oublié, invitations, résultat de vérification). Ne change pas les méthodes existantes.
- Eldad utilise le nombre de candidatures par offre pour les statistiques.
- Dès que la sécurité d'Isabelle est dans `develop`, protège tes endpoints `/moi/**` (PARTICIPANT) et ajoute l'utilisateur connecté dans tes tests (`@WithMockUser(roles = "PARTICIPANT")` ou un vrai jeton).
