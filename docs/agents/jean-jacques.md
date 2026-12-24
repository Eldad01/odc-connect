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
  spring.servlet.multipart.max-file-size=10MB
  spring.servlet.multipart.max-request-size=12MB
  app.attestations.dossier=${ATTESTATIONS_DOSSIER:./donnees/attestations}
  ```
- `.gitignore` : la ligne `backend/donnees/` (les attestations ne vont jamais dans Git).

---

## Tâches (une tâche = une pull request, dans cet ordre)

Les tâches 1 et 2 peuvent commencer tout de suite. Les tâches 3 à 6 utilisent les tables de la **migration V2** (parcours, periode_parcours, attestation) : attends qu'Eldad l'ait fusionnée dans `develop`, puis `git pull origin develop`.

### Tâche 1 : gestion des comptes (sans V2)

Ton code d'inscription (`POST /participants`) reste tel quel pour l'instant ; il sera adapté à la tâche 3. Ajoute :
- `PATCH /participants/{id}/statut` : passer un compte à ACTIF ou SUSPENDU_INACTIF (énumération `StatutCompte`). À la suspension, invalider ses jetons de renouvellement : `serviceJeton.invaliderJetons(utilisateur, TypeJeton.RAFRAICHISSEMENT)`.
- `POST /participants/{id}/reinitialisation-mot-de-passe` : l'administrateur envoie un lien de réinitialisation (jeton REINITIALISATION, `ServiceEmail.envoyerReinitialisationParAdministrateur`).
- `POST /participants/{id}/invitation` : renvoi de l'invitation (point P 2) seulement si le compte est encore INVITATION_ENVOYEE ; les anciens jetons ACTIVATION sont invalidés, un nouveau est créé et envoyé.
- Liens : `<app.frontend.url>/activation?token=...` et `<app.frontend.url>/nouveau-mot-de-passe?token=...`.
- Tests unitaires du service et tests d'intégration des endpoints (404 si le participant n'existe pas, 409 si le renvoi d'invitation est impossible).

### Tâche 2 : lecture des fichiers d'importation (sans V2)

- Une classe dédiée (par exemple `LecteurFichierParticipants`) lit un fichier **CSV** (Apache Commons CSV, UTF-8, séparateur `;` ou `,`) ou **XLSX** (Apache POI), avec une ligne d'en-tête : `nom;prenom;email;formation;statut`.
  - `formation` = intitulé exact d'une formation existante.
  - `statut` = statut de la formation pour ce participant : `EN_COURS`, `TERMINEE` ou `ABANDONNEE` (majuscules ou minuscules acceptées).
- Fichier refusé (400, message clair) s'il dépasse **5 Mo**, s'il n'est ni CSV ni XLSX, ou si l'en-tête est faux.
- Chaque ligne est contrôlée : champs vides, e-mail invalide, formation inconnue, statut inconnu, doublon dans le fichier. Résultat : la liste des lignes valides et un **rapport des lignes refusées** (numéro de ligne + motif en français).
- Pas encore d'enregistrement en base : seulement la lecture et le contrôle, avec des tests (fichier valide, fichier vide, mauvais en-tête, lignes en erreur, fichier XLSX).

### Tâche 3 : inscription et importation avec les parcours (après V2)

Rappel du modèle (V2) : un participant a **un seul parcours par formation** ; chaque parcours contient une ou plusieurs **périodes** (une par session suivie). Chaque période a ses dates, son statut, son certificat et sa propre **vérification** (EN_ATTENTE, VALIDE, REFUSE).

- `POST /participants` (ton code, à adapter) : **cinq champs obligatoires** : nom, prénom, e-mail, formation et statut (EN_COURS, TERMINEE ou ABANDONNEE).
  - Adresse **nouvelle** : compte PARTICIPANT au statut INVITATION_ENVOYEE, un parcours dans cette formation et sa **première période VALIDE** avec le statut choisi (dates vides), jeton ACTIVATION (72 h), invitation par e-mail.
  - Adresse **déjà inscrite**, formation **nouvelle** pour elle : on ajoute seulement le parcours et sa première période VALIDE (pas de second compte).
  - Adresse **déjà inscrite dans cette formation** : **409** « déjà inscrit dans cette formation » (les sessions suivantes sont déclarées par le participant lui-même, tâche 4).
- `GET /participants` : liste paginée (20 par défaut), filtres facultatifs `formationId` et `statut`.
- `POST /participants/importation` (fichier) : utilise la tâche 2, puis enregistre **par lots de 200 lignes** avec les mêmes règles ; une ligne « déjà inscrit dans cette formation » va dans le rapport des lignes refusées (réimporter un fichier ne crée donc aucun doublon). Réponse : nombre de comptes créés, de parcours ajoutés, et rapport des lignes refusées. Les e-mails partent en arrière-plan, sans faire attendre la réponse.
- Exigence : **200 lignes en moins de 5 secondes** ; pas de requête dans une boucle (charger d'un coup les adresses, formations et parcours existants).
- Tests : un test d'intégration avec un fichier de 200 lignes qui vérifie le temps, le cas 409, et un fichier importé deux fois.

### Tâche 4 : formations suivies, côté participant (US 10, après V2)

- `GET /moi/parcours` : les parcours du participant connecté, chacun avec sa formation et la liste de ses **périodes** (dates de début et de fin, statut EN_COURS / TERMINEE / ABANDONNEE, certificat obtenu, état de la vérification, motif du refus).
- `POST /moi/parcours` (multipart : formation, dates, statut, certificat + fichier) : déclarer une formation suivie avec une **attestation PDF, JPG ou PNG de 10 Mo au maximum**. La période est créée **EN_ATTENTE** (RG 13).
  - Formation **nouvelle** pour lui : création du parcours et de sa première période.
  - Formation **déjà dans ses parcours** (il l'a suivie une autre fois) : ajout d'une **nouvelle période** au parcours existant. 409 si les dates chevauchent une période existante.
- `PUT /moi/periodes/{id}` et `DELETE /moi/periodes/{id}` : seulement pour ses propres périodes, et seulement si elles sont EN_ATTENTE ou REFUSE (une période VALIDE ne se modifie plus). Si la dernière période d'un parcours est supprimée, le parcours l'est aussi.
- Attestation : jointe à **la période** qu'elle prouve ; **type vérifié sur le contenu** du fichier (signature des premiers octets), pas seulement sur l'extension ; fichier enregistré dans `app.attestations.dossier` sous un nom aléatoire (jamais le nom envoyé) ; ligne dans la table `attestation` (nom d'origine, type, taille, emplacement).
- Tests : déclaration d'une nouvelle formation, ajout d'une seconde période, dates qui se chevauchent, mauvais format, fichier trop gros, période d'un autre participant (403 ou 404).

### Tâche 5 : vérification par l'administrateur (US 10, après V2)

- `GET /periodes?verification=EN_ATTENTE` : liste paginée des périodes à vérifier (ADMIN). Chaque élément indique s'il s'agit d'un **nouveau parcours** (aucune période déjà validée dans cette formation) ou d'une **nouvelle période** d'une formation déjà validée, avec les périodes déjà validées, pour que l'administrateur voie l'historique.
- `GET /periodes/{id}/attestation` : télécharge le fichier, **seulement pour son propriétaire ou un administrateur** (RG 15).
- `PATCH /periodes/{id}/verification` : VALIDE ou REFUSE ; le **motif est obligatoire** en cas de refus.
- Une formation compte pour le filtre, les notifications et les statistiques dès qu'**au moins une période** de son parcours est VALIDE (RG 14).
- E-mail au participant après la vérification : utilise `ServiceEmail.reponseVerification(participant, periode)`, ajoutée au contrat par Paré. Si elle n'est pas encore dans `develop`, préviens Paré et Eldad (ne modifie pas le contrat toi-même).
- Tests de chaque cas, dont un PARTICIPANT qui essaie de vérifier (403).

### Tâche 6 : tests de charge de ta partie

- Importation d'un gros fichier (proche de 5 Mo) : pas d'erreur mémoire, temps raisonnable.
- Cas d'erreur des attestations : format, taille, accès réservé.

---

## Extraits du cahier des charges v2.1

**US 01 : Gestion et ajout des participants** (Administrateur, DOIT)
En tant qu'administrateur ODC, je veux inscrire manuellement un participant ou importer une liste de participants, en associant chaque participant à sa formation, afin de contrôler l'accès à la plateforme, de garantir la fiabilité des données et de réserver les opportunités aux apprenants de l'ODC.
- 1.1 L'administrateur doit pouvoir inscrire un participant avec un formulaire de cinq champs obligatoires (nom, prénom, adresse e-mail, formation suivie et statut de cette formation), en moins de 60 secondes.
- 1.2 Il doit pouvoir importer un fichier CSV ou XLSX de 5 Mo au maximum, sans limite du nombre de participants ; les lignes sont traitées par lots, et 200 lignes doivent l'être en moins de cinq secondes.
- 2.1 Après validation de l'inscription, chaque participant doit recevoir une invitation par e-mail en deux minutes au maximum.
- 2.2 L'invitation doit contenir un lien unique qui permet au participant de créer son mot de passe ; ce lien doit expirer après 72 heures.
- 3.1 L'interface doit afficher le statut de chaque compte : « Invitation envoyée », « Actif » ou « Suspendu/Inactif ».
- 3.2 L'administrateur doit pouvoir modifier un statut ou lancer une réinitialisation du mot de passe en deux clics au maximum.
- Test : étant donné un administrateur connecté et un fichier CSV de 200 participants valides, quand il lance l'importation, alors le fichier est traité en moins de cinq secondes et chaque participant reçoit son invitation en deux minutes au maximum.

**US 10 : Formations suivies** (Participant, DEVRAIT)
En tant que participant de l'ODC, je veux lister sur mon profil toutes les formations que j'ai suivies à l'ODC, afin de recevoir les offres de chacune d'elles et de montrer mon parcours.
1. Le profil doit afficher chaque formation suivie avec ses dates de début et de fin, son statut (en cours, terminée ou abandonnée) et l'obtention ou non d'un certificat.
2. Le participant doit pouvoir déclarer une autre formation de l'ODC en joignant une attestation au format PDF, JPG ou PNG, de 10 Mo au maximum.
3. Une formation déclarée reste « En attente » jusqu'à ce qu'un administrateur la valide ou la refuse en indiquant un motif.
4. Seules les formations validées sont prises en compte pour le filtre, les notifications et les statistiques.
Test : étant donné un participant connecté, quand il déclare une formation avec une attestation PDF de 2 Mo, alors elle apparaît « En attente » sur son profil et, dès qu'un administrateur la valide, il reçoit les nouvelles offres de cette formation.

**Règles de gestion**
- RG 01 : seuls les participants inscrits par un administrateur peuvent accéder à la plateforme.
- RG 02 : chaque participant a suivi au moins une formation de l'ODC ; la première est enregistrée par l'administrateur lors de l'inscription.
- RG 03 : le lien d'activation est unique et expire 72 heures après son envoi.
- RG 04 : un compte a toujours l'un des trois statuts : « Invitation envoyée », « Actif » ou « Suspendu/Inactif ».
- RG 13 : une formation déclarée par un participant est accompagnée d'une attestation (PDF, JPG ou PNG, 10 Mo au maximum) et reste « En attente » jusqu'à sa vérification par un administrateur.
- RG 14 : seules les formations validées comptent pour le filtre, les notifications et les statistiques.
- RG 15 : une attestation n'est visible que par son propriétaire et par les administrateurs.

**Endpoints (section 3.5)**
- Participants (ADMIN) : `GET` et `POST /participants`, `POST /participants/importation`, `PATCH /participants/{id}/statut`.
- Formations suivies : `GET` et `POST /moi/parcours`, `PUT` et `DELETE /moi/periodes/{id}`, `GET /periodes/{id}/attestation` ; `GET /periodes?verification=EN_ATTENTE`, `PATCH /periodes/{id}/verification`. Déclaration : PARTICIPANT ; vérification : ADMIN.

**Traitements (section 3.6)**
- Importation : fichier de 5 Mo au maximum, traité par lots de 200 lignes ; chaque ligne est contrôlée ; une adresse déjà connue reçoit un nouveau parcours au lieu d'un second compte (refusée si elle est déjà inscrite dans cette formation) ; rapport des lignes refusées avec leur motif.
- Envoi des e-mails : en arrière-plan, sans faire attendre l'utilisateur.

**Tables (après V2)**
- `utilisateur` : nom, prénom, e-mail unique, mot de passe haché, rôle, statut, nombre d'échecs, fin du blocage (plus de colonne `formation_id`).
- `parcours` : participant, formation ; **un seul par participant et par formation**.
- `periode_parcours` : parcours, date de début, date de fin (facultatives), statut (EN_COURS, TERMINEE, ABANDONNEE), certificat obtenu, vérification (EN_ATTENTE, VALIDE, REFUSE), motif du refus, date de déclaration.
- `attestation` : période, nom d'origine, type (PDF, JPG ou PNG), taille, emplacement de stockage.

**Sécurité (section 4.2)** : attestations limitées à PDF, JPG et PNG et à 10 Mo ; type vérifié sur le contenu ; accès réservé au participant concerné et aux administrateurs.

---

## Avec les autres

- `ServiceJeton` : version provisoire en attendant celle d'Isabelle (même interface).
- `ServiceEmail` : version provisoire ; Paré fournit la vraie (elle est branchée à la fusion).
- Barry, Paré et Eldad utilisent les formations validées de tes participants (filtre « mes offres », notifications, statistiques).
- Dès que la sécurité d'Isabelle est dans `develop`, protège tes endpoints (`@PreAuthorize`) et ajoute l'utilisateur connecté dans tes tests (`@WithMockUser` ou un vrai jeton).
