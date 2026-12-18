# Fiche de tâches : Jean-Jacques

**Partie :** participants, importation et formations suivies (US 01 pour les participants et les invitations, US 10).
**Branche :** `Jean-Jacques` (elle existe déjà : ne pas la recréer).
**État au 17/12/2026 :** 1 commit du 16/11 : inscription d'un participant (`ControleurParticipant`, `ParticipantCreationRequete`, `ServiceParticipant`, `POST /participants`). Il n'est pas encore dans `develop`. Ta branche est en retard sur `develop` : commence par `git pull origin develop`.

Lis d'abord `AGENTS.md` à la racine du dépôt : ses règles s'appliquent à toutes les tâches.

---

## Message de départ à donner à ton IA

> Tu travailles sur le projet ODC CONNECT (API Spring Boot). Lis `AGENTS.md` à la racine, puis `docs/agents/jean-jacques.md`. Réalise uniquement la **tâche N** de cette fiche, en respectant les règles d'`AGENTS.md` et les exigences recopiées du cahier des charges. Garde et complète le code déjà écrit (`ControleurParticipant`, `ServiceParticipant`, `ParticipantCreationRequete`) au lieu de le refaire. Inspire-toi du module Formations pour le style. Écris les tests demandés, vérifie que `.\mvnw verify` réussit, puis explique-moi simplement chaque fichier créé ou modifié.

(Remplace N par le numéro de la tâche.)

---

## Ajouts autorisés (et seulement ceux-là)

- `pom.xml` : `org.apache.commons:commons-csv` et `org.apache.poi:poi-ooxml` (dernières versions stables, numéro de version obligatoire car Spring Boot ne les gère pas).
- `application.properties` :
  ```properties
  spring.servlet.multipart.max-file-size=5MB
  spring.servlet.multipart.max-request-size=6MB
  app.attestations.dossier=${ATTESTATIONS_DOSSIER:./donnees/attestations}
  ```
- `.gitignore` : la ligne `backend/donnees/` (les attestations ne vont jamais dans Git).

---

## Tâches (une tâche = une pull request, dans cet ordre)

Les tâches 1 et 2 peuvent commencer tout de suite. Les tâches 3 à 6 utilisent les tables de la **migration V2** (parcours, attestation) : attends qu'Eldad l'ait fusionnée dans `develop`, puis `git pull origin develop`.

### Tâche 1 : gestion des comptes (sans V2)

Ton code d'inscription (`POST /participants`) reste tel quel pour l'instant ; il sera adapté à la tâche 3. Ajoute :
- `PATCH /participants/{id}/statut` : passer un compte à ACTIF ou SUSPENDU_INACTIF (énumération `StatutCompte`). À la suspension, invalider ses jetons de renouvellement : `serviceJeton.invaliderJetons(utilisateur, TypeJeton.RAFRAICHISSEMENT)`.
- `POST /participants/{id}/reinitialisation-mot-de-passe` : l'administrateur envoie un lien de réinitialisation (jeton REINITIALISATION, `ServiceEmail.envoyerReinitialisationParAdministrateur`).
- `POST /participants/{id}/invitation` : renvoi de l'invitation (point P 2) seulement si le compte est encore INVITATION_ENVOYEE ; les anciens jetons ACTIVATION sont invalidés, un nouveau est créé et envoyé.
- Liens : `<app.frontend.url>/activation?token=...` et `<app.frontend.url>/nouveau-mot-de-passe?token=...`.
- Tests unitaires du service et tests d'intégration des endpoints (404 si le participant n'existe pas, 409 si le renvoi d'invitation est impossible).

### Tâche 2 : lecture des fichiers d'importation (sans V2)

- Une classe dédiée (par exemple `LecteurFichierParticipants`) lit un fichier **CSV** (Apache Commons CSV, UTF-8, séparateur `;` ou `,`) ou **XLSX** (Apache POI), avec une ligne d'en-tête : `nom;prenom;email;formation` (`formation` = intitulé exact d'une formation existante).
- Fichier refusé (400, message clair) s'il dépasse **5 Mo**, s'il n'est ni CSV ni XLSX, ou si l'en-tête est faux.
- Chaque ligne est contrôlée : champs vides, e-mail invalide, formation inconnue, doublon dans le fichier. Résultat : la liste des lignes valides et un **rapport des lignes refusées** (numéro de ligne + motif en français).
- Pas encore d'enregistrement en base : seulement la lecture et le contrôle, avec des tests (fichier valide, fichier vide, mauvais en-tête, lignes en erreur, fichier XLSX).

### Tâche 3 : inscription et importation avec les parcours (après V2)

- `POST /participants` (ton code, à adapter) : nom, prénom, e-mail, formation.
  - Adresse **nouvelle** : compte PARTICIPANT au statut INVITATION_ENVOYEE avec un **premier parcours VALIDE** dans cette formation, jeton ACTIVATION (72 h), invitation par e-mail.
  - Adresse **déjà inscrite** : seulement un **nouveau parcours VALIDE** ; **409** si elle a déjà ce parcours.
- `GET /participants` : liste paginée (20 par défaut), filtres facultatifs `formationId` et `statut`.
- `POST /participants/importation` (fichier) : utilise la tâche 2, puis enregistre **par lots de 200 lignes** avec la même règle (nouvelle adresse = compte + parcours ; adresse connue = parcours). Réponse : nombre de comptes créés, de parcours ajoutés, et rapport des lignes refusées. Les e-mails partent en arrière-plan, sans faire attendre la réponse.
- Exigence : **200 lignes en moins de 5 secondes** ; pas de requête dans une boucle (charger d'un coup les adresses et formations existantes).
- Tests : un test d'intégration avec un fichier de 200 lignes qui vérifie le temps, et les cas 409.

### Tâche 4 : formations suivies, côté participant (US 10, après V2)

- `GET /moi/parcours` : les parcours du participant connecté (formation, dates de début et de fin, statut EN_COURS / TERMINEE / ABANDONNEE, certificat obtenu, état de la vérification, motif du refus).
- `POST /moi/parcours` (multipart : données + fichier) : déclarer une formation de l'ODC avec une **attestation PDF, JPG ou PNG de 5 Mo au maximum**. Le parcours est créé **EN_ATTENTE** (RG 13). 409 s'il a déjà un parcours dans cette formation.
- `PUT /moi/parcours/{id}` et `DELETE /moi/parcours/{id}` : seulement pour ses propres parcours, et seulement s'ils sont EN_ATTENTE ou REFUSE (un parcours VALIDE ne se modifie plus).
- Attestation : **type vérifié sur le contenu** du fichier (signature des premiers octets), pas seulement sur l'extension ; fichier enregistré dans `app.attestations.dossier` sous un nom aléatoire (jamais le nom envoyé) ; ligne dans la table `attestation` (nom d'origine, type, taille, emplacement).
- Tests : déclaration réussie, mauvais format, fichier trop gros, parcours d'un autre participant (403 ou 404).

### Tâche 5 : vérification par l'administrateur (US 10, après V2)

- `GET /parcours?verification=EN_ATTENTE` : liste paginée des parcours à vérifier (ADMIN).
- `GET /parcours/{id}/attestation` : télécharge le fichier, **seulement pour son propriétaire ou un administrateur** (RG 15).
- `PATCH /parcours/{id}/verification` : VALIDE ou REFUSE ; le **motif est obligatoire** en cas de refus.
- E-mail au participant après la vérification : utilise `ServiceEmail.envoyerResultatVerification(participant, parcours)`, ajoutée au contrat par Paré. Si elle n'est pas encore dans `develop`, préviens Paré et Eldad (ne modifie pas le contrat toi-même).
- Tests de chaque cas, dont un PARTICIPANT qui essaie de vérifier (403).

### Tâche 6 : tests de charge de ta partie

- Importation d'un gros fichier (proche de 5 Mo) : pas d'erreur mémoire, temps raisonnable.
- Cas d'erreur des attestations : format, taille, accès réservé.

---

## Extraits du cahier des charges v2.1

**US 01 : Gestion et ajout des participants** (Administrateur, DOIT)
En tant qu'administrateur ODC, je veux inscrire manuellement un participant ou importer une liste de participants, en associant chaque participant à sa formation, afin de contrôler l'accès à la plateforme, de garantir la fiabilité des données et de réserver les opportunités aux apprenants de l'ODC.
- 1.1 L'administrateur doit pouvoir inscrire un participant avec un formulaire de quatre champs obligatoires (nom, prénom, adresse e-mail et formation suivie), en moins de 60 secondes.
- 1.2 Il doit pouvoir importer un fichier CSV ou XLSX de 5 Mo au maximum, sans limite du nombre de participants ; les lignes sont traitées par lots, et 200 lignes doivent l'être en moins de cinq secondes.
- 2.1 Après validation de l'inscription, chaque participant doit recevoir une invitation par e-mail en deux minutes au maximum.
- 2.2 L'invitation doit contenir un lien unique qui permet au participant de créer son mot de passe ; ce lien doit expirer après 72 heures.
- 3.1 L'interface doit afficher le statut de chaque compte : « Invitation envoyée », « Actif » ou « Suspendu/Inactif ».
- 3.2 L'administrateur doit pouvoir modifier un statut ou lancer une réinitialisation du mot de passe en deux clics au maximum.
- Test : étant donné un administrateur connecté et un fichier CSV de 200 participants valides, quand il lance l'importation, alors le fichier est traité en moins de cinq secondes et chaque participant reçoit son invitation en deux minutes au maximum.

**US 10 : Formations suivies** (Participant, DEVRAIT)
En tant que participant de l'ODC, je veux lister sur mon profil toutes les formations que j'ai suivies à l'ODC, afin de recevoir les offres de chacune d'elles et de montrer mon parcours.
1. Le profil doit afficher chaque formation suivie avec ses dates de début et de fin, son statut (en cours, terminée ou abandonnée) et l'obtention ou non d'un certificat.
2. Le participant doit pouvoir déclarer une autre formation de l'ODC en joignant une attestation au format PDF, JPG ou PNG, de 5 Mo au maximum.
3. Une formation déclarée reste « En attente » jusqu'à ce qu'un administrateur la valide ou la refuse en indiquant un motif.
4. Seules les formations validées sont prises en compte pour le filtre, les notifications et les statistiques.
Test : étant donné un participant connecté, quand il déclare une formation avec une attestation PDF de 2 Mo, alors elle apparaît « En attente » sur son profil et, dès qu'un administrateur la valide, il reçoit les nouvelles offres de cette formation.

**Règles de gestion**
- RG 01 : seuls les participants inscrits par un administrateur peuvent accéder à la plateforme.
- RG 02 : chaque participant a suivi au moins une formation de l'ODC ; la première est enregistrée par l'administrateur lors de l'inscription.
- RG 03 : le lien d'activation est unique et expire 72 heures après son envoi.
- RG 04 : un compte a toujours l'un des trois statuts : « Invitation envoyée », « Actif » ou « Suspendu/Inactif ».
- RG 13 : une formation déclarée par un participant est accompagnée d'une attestation (PDF, JPG ou PNG, 5 Mo au maximum) et reste « En attente » jusqu'à sa vérification par un administrateur.
- RG 14 : seules les formations validées comptent pour le filtre, les notifications et les statistiques.
- RG 15 : une attestation n'est visible que par son propriétaire et par les administrateurs.

**Endpoints (section 3.5)**
- Participants (ADMIN) : `GET` et `POST /participants`, `POST /participants/importation`, `PATCH /participants/{id}/statut`.
- Formations suivies : `GET` et `POST /moi/parcours`, `GET /parcours/{id}/attestation` ; `GET /parcours?verification=EN_ATTENTE`, `PATCH /parcours/{id}/verification`. Déclaration : PARTICIPANT ; vérification : ADMIN.

**Traitements (section 3.6)**
- Importation : fichier de 5 Mo au maximum, traité par lots de 200 lignes ; chaque ligne est contrôlée ; une adresse déjà connue reçoit un nouveau parcours au lieu d'un second compte ; rapport des lignes refusées avec leur motif.
- Envoi des e-mails : en arrière-plan, sans faire attendre l'utilisateur.

**Tables (après V2)**
- `utilisateur` : nom, prénom, e-mail unique, mot de passe haché, rôle, statut, nombre d'échecs, fin du blocage (plus de colonne `formation_id`).
- `parcours` : participant, formation, date de début, date de fin, statut (EN_COURS, TERMINEE, ABANDONNEE), certificat obtenu, vérification (EN_ATTENTE, VALIDE, REFUSE), motif du refus, date de déclaration.
- `attestation` : parcours, nom d'origine, type (PDF, JPG ou PNG), taille, emplacement de stockage.

**Sécurité (section 4.2)** : attestations limitées à PDF, JPG et PNG et à 5 Mo ; type vérifié sur le contenu ; accès réservé au participant concerné et aux administrateurs.

---

## Avec les autres

- `ServiceJeton` : version provisoire en attendant celle d'Isabelle (même interface).
- `ServiceEmail` : version provisoire ; Paré fournit la vraie (elle est branchée à la fusion).
- Barry, Paré et Eldad utilisent tes parcours VALIDE (filtre « mes offres », notifications, statistiques).
- Dès que la sécurité d'Isabelle est dans `develop`, protège tes endpoints (`@PreAuthorize`) et ajoute l'utilisateur connecté dans tes tests (`@WithMockUser` ou un vrai jeton).
