# Fiche de tâches : Barry

**Partie :** offres, recherche par mot-clé et performance des offres (US 02, US 03, US 04, US 06).
**Branche :** à créer : `Barry`.
**État au 17/12/2026 :** aucune branche sur GitHub. L'entité `Offre`, le dépôt `OffreDepot`, la table `offre`, la table `offre_formation` et l'index de recherche existent déjà (socle d'Eldad).

Si ce n'est pas fait, suis le guide « ODC Connect : démarrer sur le projet », puis crée ta branche :
```powershell
git switch develop
git pull origin develop
git switch -c Barry
git push -u origin Barry
```

Lis ensuite `AGENTS.md` à la racine du dépôt : ses règles s'appliquent à toutes les tâches.

---

## Message de départ à donner à ton IA

> Tu travailles sur le projet ODC CONNECT (API Spring Boot). Lis `AGENTS.md` à la racine, puis `docs/agents/barry.md`. Réalise uniquement la **tâche N** de cette fiche, en respectant les règles d'`AGENTS.md` et les exigences recopiées du cahier des charges. Inspire-toi du module Formations pour le style du code. Écris les tests demandés, vérifie que `.\mvnw verify` réussit, puis explique-moi simplement chaque fichier créé ou modifié.

(Remplace N par le numéro de la tâche.)

---

## Ajouts autorisés (et seulement ceux-là)

- `pom.xml` : `spring-boot-starter-cache` et `com.github.ben-manes.caffeine:caffeine` (versions gérées par Spring Boot, ne pas en mettre).
- Modifications du socle permises pour ta partie : entité `Offre` (type de l'offre en énumération), `OffreDepot` (requêtes), nouvelle énumération `TypeOffre`. Pas de changement de la table : la colonne `type_contrat` reste un texte.

---

## Tâches (une tâche = une pull request, dans cet ordre)

Les tâches 1 à 4 peuvent commencer tout de suite. La tâche 5 attend la **migration V2** d'Eldad et la **sécurité** d'Isabelle.

### Tâche 1 : publication et gestion des offres (US 04, ADMIN)

- Énumération `TypeOffre` : STAGE, EMPLOI, FORMATION, AUTRE (point I 2) ; champ `typeContrat` de `Offre` en `@Enumerated(EnumType.STRING)`.
- `POST /offres` : six champs obligatoires validés (titre, organisation, type, description, compétences requises, e-mail ou lien de candidature) + au moins une formation ciblée (RG 05, ids existants sinon 400). Date limite **facultative** (point I 1) mais, si elle est donnée, dans le futur. Réponse 201 avec l'offre créée.
- À la publication : émettre `OffrePublieeEvenement(offre.getId())` avec `ApplicationEventPublisher` (contrat du socle, Paré l'écoute pour les notifications).
- `PUT /offres/{id}` (remplacement complet), `PATCH /offres/{id}` (seulement les champs envoyés), `PATCH /offres/{id}/cloture` (statut CLOTUREE), `DELETE /offres/{id}` (204).
- Auteur de l'offre : l'administrateur connecté. En attendant la sécurité d'Isabelle, isole la récupération de l'utilisateur connecté dans une seule méthode, facile à brancher plus tard.
- Tests : création valide, champ manquant (400), formation inconnue (400), offre inconnue (404), clôture, suppression, événement bien émis.

### Tâche 2 : consultation et filtre (US 02, US 03)

- `GET /offres` : liste **paginée** (20 par défaut) des offres **ouvertes**, triées par date de publication décroissante. Une offre est ouverte si son statut est ACTIVE **et** si sa date limite est vide ou dans le futur (filtre fait dans la requête, RG 06 : une offre dont la date limite vient de passer n'apparaît jamais comme ouverte, même avant la tâche d'expiration).
- Filtre `formation` (id) : seulement les offres qui ciblent cette formation (US 03). Liste vide si aucune : c'est le front qui affiche « Aucune opportunité disponible pour cette formation ».
- Filtre `statut` réservé à l'ADMIN (pour voir aussi les offres clôturées ou expirées).
- Chaque élément de la liste : id, titre, type, organisation, date limite, date de publication (US 02, critère 2). Utilise un DTO de résumé, sans la description.
- `GET /offres/{id}` : détail complet (description, compétences, contact de candidature, formations ciblées, statut). Une offre clôturée ou expirée reste consultable mais son statut le dit clairement.
- **Pas de requête dans une boucle** : les formations ciblées sont chargées avec l'offre (`JOIN FETCH` ou `@EntityGraph`).
- Tests d'intégration : tri, pagination, filtre, offre expirée absente de la liste.

### Tâche 3 : recherche par mot-clé (US 06)

- Paramètre `motCle` sur `GET /offres`, combinable avec `formation`.
- Recherche plein texte de PostgreSQL sur le titre, l'organisation et la description, **insensible aux majuscules et aux accents**, sur les offres ouvertes seulement (RG 09).
- Utilise **exactement** l'expression de l'index déjà créé par V1, sinon l'index ne sert pas :
  `to_tsvector('fr_sans_accent', titre || ' ' || organisation || ' ' || description) @@ plainto_tsquery('fr_sans_accent', :motCle)` (requête native paramétrée).
- Tests : « java » trouve « Stage développeur Java » ; « developpeur » trouve « développeur » ; mot-clé combiné au filtre ; mot-clé sans résultat.

### Tâche 4 : performance pour 1 000 utilisateurs simultanés

- **Compteur de consultations** : à chaque `GET /offres/{id}`, une seule requête `UPDATE offre SET nombre_consultations = nombre_consultations + 1 WHERE id = :id` (`@Modifying`), sans relire ni réenregistrer l'offre.
- **Cache** de la liste des offres (Spring Cache + Caffeine) : **30 secondes au maximum**, pour qu'une offre publiée reste visible en moins de 60 secondes. Vider le cache à chaque création, modification, clôture ou suppression.
- Vérifie le plan des requêtes (`EXPLAIN ANALYZE` sur une base de test remplie de quelques milliers d'offres) : la liste, le filtre et la recherche doivent utiliser les index.
- Tests : le compteur augmente de 1 par consultation ; une offre créée apparaît dans la liste après vidage du cache.

### Tâche 5 : filtre « mes offres » (après V2 et la sécurité)

- Paramètre `mesFormations=true` sur `GET /offres` pour un PARTICIPANT : offres qui ciblent l'une de ses formations **validées**, c'est-à-dire un parcours avec au moins une période VALIDE (RG 14).
- Protection des endpoints avec `@PreAuthorize` : lecture pour tout utilisateur connecté, écriture pour ADMIN.

---

## Extraits du cahier des charges v2.1

**US 02 : Consultation des opportunités professionnelles** (Participant, DOIT)
En tant que participant de l'ODC, je veux consulter les opportunités professionnelles disponibles sur une plateforme unique, afin de ne manquer aucune offre susceptible de correspondre à mon profil et à mes compétences.
1. Lorsqu'au moins une offre active existe, la liste des offres doit s'afficher en moins de trois secondes.
2. Chaque offre doit présenter au minimum son titre, son type, l'organisation émettrice, la date limite de candidature et la date de publication.
3. La page de détails d'une offre doit présenter la description, les informations utiles et le lien ou les instructions de candidature.
4. Une offre expirée ne doit pas être présentée comme encore ouverte aux candidatures.

**US 03 : Filtrage des opportunités par formation** (Participant, DOIT)
1. La plateforme doit proposer un filtre contenant les formations prises en charge par l'ODC.
2. 100 % des offres affichées doivent correspondre à la formation choisie ou être identifiées comme accessibles à toutes les formations.
3. Les résultats du filtre doivent s'afficher en moins de deux secondes.
4. Si aucune offre ne correspond, le message « Aucune opportunité disponible pour cette formation » doit s'afficher.
5. Le participant doit pouvoir réinitialiser le filtre en un clic pour retrouver toutes les offres actives.

**US 04 : Publication et gestion des opportunités** (Administrateur, DOIT)
- 1.1 Le formulaire doit comporter six champs obligatoires : titre, organisation émettrice, type de contrat, description, compétences requises, et adresse e-mail ou lien de candidature.
- 1.2 Il doit proposer un sélecteur pour cibler une ou plusieurs formations.
- 2.1 Le système doit vérifier que tous les champs obligatoires sont renseignés et valides avant la publication.
- 2.2 Une offre publiée doit être visible par les apprenants ciblés en moins de 60 secondes, et un message doit confirmer la publication.
- 3.1 La modification ou la clôture d'une offre doit être possible en trois clics au maximum depuis le tableau de bord.
- 3.2 Une offre clôturée ou expirée ne doit plus apparaître parmi les offres actives ni être présentée comme ouverte.

**US 06 : Recherche par mot-clé** (Participant, DEVRAIT)
1. Recherche sur le titre, l'organisation et la description des offres actives, sans tenir compte des majuscules ni des accents.
2. Résultats en moins de deux secondes sur une connexion mobile 3G.
3. Combinable avec le filtre par formation (US 03).
4. Si aucune offre ne correspond, le message « Aucune opportunité ne correspond à votre recherche » doit s'afficher.
Test : étant donné des offres actives dont l'une s'intitule « Stage développeur Java », quand un participant saisit « java », alors cette offre apparaît dans les résultats en moins de deux secondes.

**Règles de gestion**
- RG 05 : une offre cible une ou plusieurs formations.
- RG 06 : une offre clôturée ou expirée n'est jamais présentée comme ouverte aux candidatures.
- RG 09 : la recherche par mot-clé ne porte que sur les offres actives.
- RG 14 : seules les formations validées comptent pour le filtre, les notifications et les statistiques.

**Endpoints (section 3.5)** : `GET /offres` (filtres formation, motCle, statut), `GET /offres/{id}` ; `POST`, `PUT`, `PATCH`, `DELETE` et `PATCH …/cloture`. Lecture : connecté ; écriture : ADMIN.

**Performance (section 4.1)**
- Liste des offres : moins de 3 secondes (pagination, index, réponses compressées).
- Filtre et recherche : moins de 2 secondes (faits par la base, avec index).
- Publication : offre visible en moins de 60 secondes (cache de 30 secondes au maximum).
- Montée en charge : 1 000 utilisateurs connectés en même temps qui consultent des offres : 95 % des réponses en moins de 3 secondes et moins de 1 % d'erreurs (test k6 mené par Eldad).

**Table `offre` (V1)** : `titre`, `organisation`, `type_contrat`, `description`, `competences_requises`, `contact_candidature`, `date_publication`, `date_limite` (facultative), `statut` (ACTIVE, CLOTUREE, EXPIREE), `auteur_id`, `nombre_consultations`. Lien avec les formations : table `offre_formation`.

---

## Avec les autres

- L'expiration automatique (passage à EXPIREE toutes les 15 minutes) et les notifications sont faites par Paré ; toi, tu émets seulement l'événement à la publication.
- Eldad utilise ton compteur de consultations pour les statistiques, et lance le test de charge avec toi.
- Dès que la sécurité d'Isabelle est dans `develop`, ajoute l'utilisateur connecté dans tes tests (`@WithMockUser(roles = "ADMIN")` ou un vrai jeton).
