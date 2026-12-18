# ODC CONNECT : règles pour les agents IA

Ce fichier est lu automatiquement par la plupart des agents de code (Claude Code via CLAUDE.md, GitHub Copilot, Cursor, Codex…).
Si ton IA ne le lit pas toute seule, donne-lui ce fichier et ta fiche de tâches (`docs/agents/<ton_prenom>.md`) au début de la conversation.

## Le projet

ODC CONNECT est une plateforme qui centralise les offres (stages, emplois, formations) destinées aux anciens participants de l'Orange Digital Center. Ce dépôt contient l'API REST (back-end). La référence fonctionnelle est le **cahier des charges v2.1** ; les extraits utiles sont recopiés dans chaque fiche de `docs/agents/`.

## Technologies

- Java 25, Spring Boot 4.1 (Maven, wrapper `mvnw`), dans le dossier `backend/`.
- PostgreSQL 18 (Docker, port 5433 sur le poste), Spring Data JPA, Flyway (`spring.jpa.hibernate.ddl-auto=validate`).
- Validation : Jakarta Bean Validation. Documentation : springdoc-openapi (Swagger).
- Tests : JUnit 5, Mockito, Testcontainers (Docker doit être lancé).

## Commandes

```powershell
docker compose up -d db          # à la racine du dépôt
cd backend
.\mvnw spring-boot:run           # lance l'API sur http://localhost:8080
.\mvnw verify                    # compile et lance tous les tests (comme la CI)
```

## Organisation du code (paquet `com.odc.backend`)

| Dossier | Contenu | Nom des classes |
|---|---|---|
| `entite` | Entités JPA et énumérations | `Offre`, `StatutOffre` |
| `depot` | Interfaces Spring Data | `OffreDepot` |
| `service` | Logique métier, `@Transactional` | `ServiceOffre` |
| `controleur` | `@RestController` | `ControleurOffre` |
| `dto` | `record` reçus et renvoyés | `OffreRequete`, `OffreReponse` |
| `convertisseur` | Entité vers DTO | `OffreConvertisseur` |
| `exception` | Exceptions métier et `GestionnaireErreurs` | `ConflitException` |
| `securite` | Spring Security, JWT | `FiltreJwt` |
| `planificateur` | Tâches `@Scheduled` | `TacheExpiration` |
| `configuration` | Configuration commune | `ConfigurationCors` |

Exemple complet à imiter : le module Formations (`ControleurFormation`, `ServiceFormation`, `FormationDepot`, `FormationRequete`, `FormationReponse`, `FormationConvertisseur`).

## Conventions

- Noms de classes, méthodes, variables, messages et commentaires **en français**, sans accents dans les identifiants.
- Adresses de l'API en français, en minuscules, au pluriel (`/offres`, `/moi/favoris`).
- Les contrôleurs ne contiennent pas de logique : ils appellent un service.
- Les DTO sont des `record` validés avec `@Valid` ; messages d'erreur en français.
- Les listes sont paginées (`Pageable` : 20 par défaut, 100 au maximum).
- Erreurs : lever les exceptions du paquet `exception` (`RessourceIntrouvableException` 404, `ConflitException` 409, `RequeteInvalideException` 400, `LienExpireException` 410). `GestionnaireErreurs` renvoie le format commun. Ne pas créer d'autre format d'erreur.
- Aucun mot de passe, jeton ou donnée personnelle dans les journaux.
- Pas de requête dans une boucle ; utiliser des requêtes JPA ou SQL paramétrées.

## Contrats partagés (ne pas changer leur signature)

- `ServiceJeton` : créer, consommer et invalider des jetons à usage unique. Version provisoire : `ServiceJetonProvisoire`.
- `ServiceEmail` : envoi des e-mails. Version provisoire : `ServiceEmailProvisoire`.
- `OffrePublieeEvenement(Long offreId)` : événement émis à la publication d'une offre.

Pour avancer sans attendre les autres, utiliser les versions provisoires ou Mockito.

## Règles strictes

1. Travailler uniquement sur la branche du membre, jamais sur `develop` ou `main`. Le travail arrive dans `develop` par pull request.
2. **Base de données** : ne jamais modifier un script Flyway existant (`V1__...`, `V2__...`). Ne pas créer de nouveau script : si la base doit changer, l'écrire dans la description de la pull request, Eldad s'en occupe.
3. Ne pas modifier `compose.yaml`, `pom.xml`, `application.properties`, `.env.example`, `.github/` ni le code des autres membres. Seule exception : les ajouts que la fiche du membre autorise mot pour mot (dépendances, propriétés), et rien d'autre.
   Les liens envoyés par e-mail commencent par l'adresse du front, lue avec `@Value("${app.frontend.url:http://localhost:4200}")`, par exemple `<app.frontend.url>/activation?token=...` ou `<app.frontend.url>/nouveau-mot-de-passe?token=...`.
4. Ne jamais lire, afficher ni envoyer le fichier `.env`.
5. Chaque service a des tests unitaires (JUnit 5, Mockito) et chaque endpoint des tests d'intégration (Testcontainers, `@Import(TestcontainersConfiguration.class)`). `.\mvnw verify` doit réussir avant la pull request.
6. Une pull request = une tâche de la fiche. Petites pull requests, faciles à relire.
7. La description de chaque pull request explique simplement, en français, le rôle de chaque fichier ajouté ou modifié : le membre doit pouvoir l'expliquer au formateur.
