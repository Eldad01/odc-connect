# Sources et références

Consultées le 23 décembre 2026. Les captures Skool sont dans le dossier [`captures/`](captures/).

## 1. Documents du dépôt ODC CONNECT

- `AGENTS.md` : règles de travail, conventions de nommage, contrats partagés et interdictions (Flyway, fichiers protégés, `.env`).
- `docs/agents/isabelle.md` : sécurité, authentification, JWT, mots de passe, jetons.
- `docs/agents/jean-jacques.md` : participants, import CSV/XLSX, parcours, attestations, tâches 1 à 6.
- `docs/agents/barry.md` : offres, favoris, notifications, statistiques.
- `docs/agents/pare.md` : e-mails, favoris, candidatures, notifications.
- `docs/deploiement.md` : Docker Compose, Nginx, HTTPS, Let's Encrypt.
- `docs/sauvegarde.md` : sauvegarde et restauration PostgreSQL.
- `backend/src/main/resources/db/migration/V1__creation_tables.sql` et `V2__parcours_periodes_candidatures.sql` : schéma existant.
- `backend/pom.xml`, `frontend/package.json`, `frontend/src/app/app.routes.ts` : technologies et routes existantes.

## 2. Skool (inspiration fonctionnelle)

- Page publique de découverte : <https://www.skool.com/discovery>
- Communauté BizOS (page publique) : <https://www.skool.com/bizos/about>
- Communauté IA (page publique) : <https://www.skool.com/intelligenceartificielle>
- Centre d'aide Skool : <https://help.skool.com/>
- Catégorie « How Skool Works » : <https://help.skool.com/category/118-how-skool-works>

### Captures locales

| Fichier | Contenu |
|---|---|
| `captures/01-skool-decouverte-communautes.jpeg` | Page de découverte des communautés et catégories (vue complète). |
| `captures/02-skool-page-communaute-bizos.jpeg` | Page publique de la communauté BizOS (présentation, membres, administrateurs). |
| `captures/03-skool-centre-aide-fonctionnalites.jpeg` | Centre d'aide Skool et entrées sur les fonctionnalités. |
| `captures/04-skool-communaute-ia-classroom-interne.jpeg` | Aperçu de la structure interne d'une communauté (onglets Community, Classroom, Calendar, Members, About). |
| `captures/05-skool-communaute-ia-publique.jpeg` | Page publique de la communauté « Communauté IA ». |
| `captures/06-mobile-IMG_9090.png` à `06-mobile-IMG_9102.png` | 13 captures mobiles fournies par le client le 23 décembre 2026 : notifications, chats, annuaire des membres, profils (le sien et celui d'un autre membre), composer de publication (titre, médias, catégorie, sondage), calendrier, fil mobile et navigation. |

> La communauté `skool.com/intelligenceartificielle` est privée : le lien `/feed` redirige vers la page de connexion Skool. Le client a fourni les captures des écrans internes mobiles, qui servent de référence visuelle pour la v1 ; aucun accès de démonstration supplémentaire n'est nécessaire.
>
> Le lien fourni `https://www.skool.com/intelligenceartificielle` ouvre la page publique « Communauté IA » (couverture, description, 88,3k membres, 4 administrateurs) ; le lien interne `https://www.skool.com/-/feed` exige une connexion.

## 3. Sécurité

- Spring Security — JWT : <https://docs.spring.io/spring-security/reference/servlet/oauth2/resource-server/jwt.html>
- OWASP Top 10 : <https://owasp.org/www-project-top-ten/>
- OWASP Authorization Cheat Sheet : <https://cheatsheetseries.owasp.org/cheatsheets/Authorization_Cheat_Sheet.html>
- OWASP File Upload Cheat Sheet : <https://cheatsheetseries.owasp.org/cheatsheets/File_Upload_Cheat_Sheet.html>
- OWASP JSON Web Token Cheat Sheet : <https://cheatsheetseries.owasp.org/cheatsheets/JSON_Web_Token_for_Java_Cheat_Sheet.html>
- Bucket4j (limitation de débit) : <https://bucket4j.com/>
- Apache Tika (détection du type réel des fichiers) : <https://tika.apache.org/>
- Thumbnailator (redimensionnement d'images) : <https://github.com/coobird/thumbnailator>
- ClamAV (antivirus, optionnel) : <https://docs.clamav.net/>
- OWASP Dependency-Check : <https://owasp.org/www-project-dependency-check/>
- Trivy (scan des images Docker) : <https://trivy.dev/>

## 4. Stockage, temps réel et notifications

- MinIO / stockage compatible S3 : <https://min.io/docs/minio/linux/developers/s3-api.html>
- SDK AWS S3 (compatible MinIO/OVH/Scaleway) : <https://docs.aws.amazon.com/sdk-for-java/latest/developer-guide/s3.html>
- Spring WebSocket et STOMP : <https://docs.spring.io/spring-framework/reference/web/websocket/stomp.html>
- Firebase Cloud Messaging pour le web : <https://firebase.google.com/docs/cloud-messaging/web/get-started>
- WhatsApp — centre d'aide : <https://faq.whatsapp.com/>
- Lien officiel `wa.me` : <https://wa.me/>
- Brevo (e-mails transactionnels) : <https://developers.brevo.com/>
- MailerSend : <https://developers.mailersend.com/>
- Amazon SES : <https://docs.aws.amazon.com/ses/>

## 5. Performance, fiabilité et exploitation

- Spring Boot Actuator : <https://docs.spring.io/spring-boot/reference/actuator/index.html>
- Micrometer : <https://docs.micrometer.io/micrometer/reference/>
- Prometheus : <https://prometheus.io/docs/introduction/overview/>
- Grafana : <https://grafana.com/docs/>
- Uptime Kuma : <https://github.com/louislam/uptime-kuma>
- k6 (tests de charge) : <https://k6.io/docs/>
- ShedLock (verrouillage des tâches planifiées multi-instances) : <https://github.com/lukas-krecan/ShedLock>
- Spring Cache : <https://docs.spring.io/spring-framework/reference/integration/cache.html>
- Caffeine : <https://github.com/ben-manes/caffeine>
- Spring — tâches asynchrones et planifiées : <https://docs.spring.io/spring-framework/reference/integration/scheduling.html>
- PostgreSQL — recherche plein texte (option future, hors v1) : <https://www.postgresql.org/docs/current/textsearch.html>
- PostgreSQL — extension `pg_trgm` (option future, hors v1) : <https://www.postgresql.org/docs/current/pgtrgm.html>
- Angular CDK : <https://material.angular.dev/cdk/categories>
- Angular Service Worker / PWA : <https://angular.dev/ecosystem/service-workers>

## 6. Sources internes utilisées pour l'état des lieux

- `backend/src/main/java/com/odc/backend/entite/Role.java` : rôles existants `ADMIN` et `PARTICIPANT`.
- `backend/src/main/java/com/odc/backend/entite/TypeNotification.java` : types existants `NOUVELLE_OFFRE` et `RAPPEL`.
- `backend/src/main/java/com/odc/backend/controleur/ControleurParticipant.java` : endpoints admin participants.
- `backend/src/main/java/com/odc/backend/controleur/ControleurParcours.java` : endpoints parcours.
- `backend/src/main/java/com/odc/backend/entite/Offre.java` : champs existants des offres.
