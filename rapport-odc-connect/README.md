# Dossier de cadrage ODC CONNECT

Ce dossier contient le rapport demandé par le chef de projet ODC CONNECT : périmètre fonctionnel révisé (inspiré de Skool), priorités, captures, stratégie de livraison et recommandations techniques (sécurité, fiabilité, montée en charge). Il est en **version 1.1 consolidée du 23 décembre 2026** : il intègre les captures mobiles Skool fournies par le client et arbitre les points ajoutés (nom affiché, recherche, Follow/Followers, sondages, checklist d'accueil, page À propos, bannière événement, statut « en ligne », filtre Modérateurs).

## Par où commencer ?

| Ordre | Fichier | Pour qui ? | Ce qu'on y trouve |
|---|---|---|---|
| 1 | [`RAPPORT-ODC-CONNECT.md`](RAPPORT-ODC-CONNECT.md) | Chef de projet, client, puis Claude | Le rapport complet en français simple : résumé exécutif, décisions validées, priorités MoSCoW, fonctionnement concret, feuille de route, boîte à outils, points à valider et journal de consolidation. |
| 2 | [`MATRICE-FONCTIONNALITES.csv`](MATRICE-FONCTIONNALITES.csv) | Chef de projet et équipe | La liste des fonctionnalités au format tableur (séparateur `;`, encodage UTF-8), avec priorité, phase, badge de première démo et effort indicatif. |
| 3 | [`ANNEXE-TECHNIQUE-POUR-CLAUDE.md`](ANNEXE-TECHNIQUE-POUR-CLAUDE.md) | Claude / développeurs | Les précisions d'implémentation : modèle de données proposé, permissions, endpoints, sécurité, tests, ordre de mise en œuvre. À lire **après validation** du rapport principal. |
| 4 | [`SOURCES.md`](SOURCES.md) | Tous | Les pages Skool, documents du dépôt et références techniques utilisées, avec la liste des captures. |
| 5 | [`captures/`](captures/) | Tous | Les captures Skool : 5 pages publiques/aperçus et 13 captures mobiles fournies par le client. |

## Règles à rappeler à Claude

- Le rapport principal est la référence fonctionnelle ; l'annexe technique est la référence de mise en œuvre.
- Fonctions **présentes en v1** : groupes par formation, fil global et fils de groupe, publications (titre + texte, image, vidéo, fichier, lien), catégories, commentaires, likes, épinglage, **sondages**, **checklist d'accueil**, page **À propos** (image ou vidéo + galerie), compteur de membres et **en ligne**, annuaire filtres **Membres / Modérateurs / Administrateurs / En ligne**, profils publics (avatar, bio, formations, contributions, bouton Chat), notifications avec filtres et « tout marquer comme lu », calendrier (vues mois/liste, bouton Aujourd'hui, bannière prochain événement), Classroom, opportunités avec PDF et « Clôturée ».
- **Pas de nom d'utilisateur public (@handle)** : affichage nom + prénom, homonymes acceptés ; e-mail unique pour la connexion.
- **Pas de barre de recherche globale ni par groupe** en v1 : uniquement des filtres simples dans les listes.
- **Retirés** : déclaration de formation/attestation/vérification admin, candidature directe, gamification (points, niveaux, classements), Follow/Followers, nom d'utilisateur, recherche globale, blocage entre membres, découverte publique, paiements, hébergement de live, questions d'adhésion/AutoDM.
- **Chat interne en bêta** (liste des conversations, non lus, point en ligne, tout marquer comme lu) ; **WhatsApp plus tard** (bouton « Bientôt »).
- Les fonctions marquées **« Bientôt »** ou **« Bêta »** restent visibles dans la navigation, avec un message clair, sans bouton cassé.
- Aucun script Flyway ne doit être créé ou modifié par un membre : toute évolution de base est décrite dans la pull request et rédigée par Eldad.
- Ne pas modifier `compose.yaml`, `pom.xml`, `application.properties`, `.env.example`, `.github/` ni le code des autres membres sans autorisation prévue par les fiches.
- Ne jamais lire, afficher ni envoyer le fichier `.env`. Aucun secret, mot de passe, jeton ni donnée personnelle dans les journaux ou la documentation.
- Une tâche = une petite pull request, avec tests unitaires et d'intégration ; `.\mvnw verify` doit être vert avant la pull request.

## Limite connue sur les captures

La communauté `skool.com/intelligenceartificielle` est privée : sans compte membre connecté, seuls la page publique et quelques aperçus sont visibles. Le client a fourni le 23 décembre 2026 **13 captures mobiles des écrans internes** (notifications, chats, annuaire, profils, composer, calendrier, fil), qui servent désormais de référence visuelle pour la v1. Aucun accès de démonstration supplémentaire n'est nécessaire.

## État du dossier

- Rapport principal v1.1 : consolidé, prêt à relire et à valider (journal de consolidation au chapitre 12).
- Annexe technique : mise à jour avec les compléments (nom affiché, annuaire/profils/présence, page À propos/galerie, sondages, checklist, bannière, notifications/chat) ; prête pour Claude après validation.
- Matrice : mise à jour et prête à ouvrir dans Excel/LibreOffice.
- Captures : 18 images dans `captures/` (5 publiques/aperçus + 13 mobiles).
- Aucun fichier protégé du dépôt n'a été modifié ; seul ce dossier a été ajouté.
