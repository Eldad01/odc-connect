# ODC CONNECT — Rapport de cadrage fonctionnel et technique

**Version :** 1.1 — 23 décembre 2026  
**Auteur :** Jean-Jacques, à partir des échanges avec le client ODC et de l'étude de Skool  
**Destinataires :** chef de projet ODC CONNECT (lecture simple) et Claude (mise en œuvre avec l'annexe technique)  
**Statut :** version consolidée, à valider

> **Comment lire ce rapport ?**  
> Ce document principal est écrit en français simple, sans jargon, pour que le chef de projet et le client puissent décider. Toutes les précisions pour développeur (noms des tables, adresses de l'API, règles de sécurité, découpage des tâches) sont dans le fichier séparé **`ANNEXE-TECHNIQUE-POUR-CLAUDE.md`**. Les captures Skool sont dans le dossier **`captures/`**.

> **Consolidation du 23 décembre 2026 (v1.1) :** cette version intègre les décisions issues des captures mobiles Skool fournies par le client (voir `captures/06-mobile-*.png`). Points ajoutés ou arbitrés : **pas de nom d'utilisateur public** (affichage nom + prénom, e-mail unique pour la connexion) ; **pas de barre de recherche globale ni par groupe** ; **Follow/Followers retirés** ; **sondages** dans les publications ; **checklist d'accueil « Welcome! Start here »** ; **nombre de membres et statut « en ligne »** ; **page À propos par groupe** avec image de présentation ou vidéo et galerie ; **bannière du prochain événement** dans le fil ; **filtre « Modérateurs » distinct de « Administrateurs »** dans l'annuaire. Les décisions déjà prises en session principale sont conservées : chat interne en bêta et WhatsApp plus tard, retrait de la déclaration/attestation et de la candidature directe, gamification exclue.

---

## 1. Résumé exécutif

### 1.1 L'essentiel en quelques lignes

ODC CONNECT est un **espace privé** pour les anciens participants de l'Orange Digital Center. On y trouve :

- un **annuaire** des participants et leurs formations, avec filtres Membres / Modérateurs / Administrateurs / En ligne et une fiche profil (bio, formations, statut en ligne, date d'inscription, contributions, bouton Chat) ;
- des **espaces par formation** (comme les groupes d'une communauté Skool), avec un **fil de publications** (texte, image, vidéo, fichier, lien, **sondage**), une **checklist d'accueil**, des **ressources de cours**, un **calendrier** (vues mois et liste, **bannière du prochain événement**), la liste des **membres** (dont le nombre de membres et de personnes **en ligne**) et une page **À propos** (description, image de présentation ou vidéo, galerie) ;
- un **fil global** qui rassemble les publications de tous les groupes du participant ;
- une page **Opportunités** (stages, emplois, formations) publiée **uniquement par l'ODC**, avec filtres, documents PDF et lien de candidature externe ;
- des outils de **confiance et de modération** : règles affichées, signalements, rôle de **modérateur/formateur** ;
- des **notifications** pour les nouvelles opportunités et, plus tard, pour les publications et événements, avec « tout marquer comme lu » et des filtres simples ;
- une expérience **mobile proche de Skool** (captures fournies par le client) : navigation par onglets, fil, profil, annuaire, messagerie, notifications.

Le projet doit rester **simple et réaliste** : on ne construit pas toutes les fonctionnalités de Skool en même temps. Certaines sont indispensables pour la première version, d'autres seront visibles dans l'interface avec la mention **« Bientôt »** ou **« Bêta »**, et quelques-unes sont **retirées** du périmètre.

### 1.2 Ce que nous livrons d'abord, ce qui vient après, ce qui est retiré

| Niveau | Ce que cela veut dire | Exemples |
|---|---|---|
| **Indispensable — maintenant** | C'est le cœur de la première version utilisable et présentable à l'ODC. | Inscription par lien, téléphone privé, groupes et fils, publications/catégories/commentaires/likes, page À propos, compteur de membres et « en ligne », profils publics, opportunités avec PDF, annuaire filtres Membres/Modérateurs/Administrateurs/En ligne, règles, signalements, ressources, calendrier, modérateur. |
| **Recommandé — dans la foulée** | Nécessaire pour une version complète et fiable, mais peut être montré en « Bêta » ou « En cours » à la première démo. | Sondages, checklist d'accueil, bannière du prochain événement, messagerie interne bêta, notifications (filtres et « tout marquer comme lu »), auto-suspension/suppression, rappels d'événements, import de participants. |
| **Souhaitable — plus tard** | Fonctionnalité utile mais secondaire ; on l'affiche « Bientôt » sans la développer tout de suite. | Lien de recrutement avec validation automatique, bouton WhatsApp, notifications push, vidéo avancée. |
| **Retiré** | On ne le développe pas dans cette version ; une justification est donnée. | Déclaration de formation + attestation + vérification admin, candidature directe, gamification, questions d'adhésion, paiements, hébergement de live, Follow/Followers, nom d'utilisateur public (@handle), recherche globale/par groupe. |

### 1.3 Recommandations principales

1. **Ne pas tout développer en même temps.** On garde le socle existant (Spring Boot, PostgreSQL, Angular) et on ajoute d'abord la communauté (comptes, groupes, fils, opportunités). Les fonctions « Bientôt » restent visibles dans le menu, avec une explication claire au clic, sans bouton cassé.
2. **Un seul serveur applicatif bien organisé** plutôt que plusieurs petits services. C'est plus simple pour l'équipe, moins cher, plus fiable et suffisant pour 1 000 utilisateurs connectés en même temps.
3. **La sécurité et la confidentialité dès le départ** : le téléphone est obligatoire, unique et strictement privé ; chaque action est vérifiée côté serveur ; les fichiers sont contrôlés ; les sauvegardes sont testées.
4. **Des outils standards et gratuits** : sécurité Spring, stockage de fichiers compatible S3 ou disque protégé, cache Caffeine, limitation de débit Bucket4j, messagerie temps réel Spring WebSocket pour la bêta. Pas de Kubernetes, Kafka, Elasticsearch ni WhatsApp Business API pour cette version.
5. **Préparer la montée en charge sans surdimensionner** : pagination, index, cache, traitement des e-mails en arrière-plan, stockage des médias hors de la base, tests de charge avec k6.
6. **Retirer proprement ce qui n'est plus pertinent** (déclaration de formation/attestation, candidature directe) sans casser la base : on masque les écrans et endpoints, on laisse les tables dormantes, Eldad décide d'un éventuel nettoyage plus tard.

### 1.4 Décisions à valider par le chef de projet

Les hypothèses détaillées sont au chapitre 6. Les voici en résumé :

- [ ] **Un groupe = une formation** (comme une communauté Skool ; extensible plus tard à plusieurs groupes par formation).
- [ ] **Le fil global** montre les publications de mes groupes + les annonces officielles ODC.
- [ ] **Lien d'inscription** : un lien par campagne (réutilisable, avec date d'expiration et nombre d'utilisations max), le participant saisit son e-mail.
- [ ] **Deuxième formation** : le participant envoie une demande, l'administrateur accepte ou refuse.
- [ ] **Nom affiché** : pas de nom d'utilisateur public ; affichage nom + prénom (homonymes acceptés), e-mail unique pour la connexion.
- [ ] **Annuaire et profils** : filtres Membres / Modérateurs / Administrateurs / En ligne ; bio, avatar, formations, date d'inscription, contributions, bouton Chat ; téléphone et e-mail jamais visibles.
- [ ] **Modérateur/formateur** : compte léger, temporaire, rattaché à un groupe/module, sans être compté comme participant ; apparaît dans le filtre « Modérateurs », distinct de « Administrateurs ».
- [ ] **Messagerie** : chat interne en bêta ; bouton WhatsApp plus tard ; numéro jamais visible dans l'annuaire.
- [ ] **Notifications de publications** : désactivées par défaut, activables par groupe, avec résumé pour éviter les e-mails trop nombreux.
- [ ] **Fonctions de présentation validées** : sondages dans les publications, checklist d'accueil « Welcome! Start here », page À propos par groupe (image ou vidéo + galerie), bannière du prochain événement, nombre de membres et « en ligne ».
- [ ] **Pas de recherche globale ni par groupe** en v1 : uniquement des filtres simples dans les listes.
- [ ] **Suppression de compte** : demande confirmée, délai de 30 jours puis anonymisation, contenu conservé sans identité.

---

## 2. Ce que nous avons compris du besoin

### 2.1 Le contexte ODC

L'Orange Digital Center accompagne des participants dans des formations (par exemple Full Stack, composé de modules Frontend, Backend et Softskills). Ces formations sont surtout **en présentiel**, avec des devoirs programmés et un agenda connu dès le premier jour. L'ODC recrute rarement directement : elle relaie surtout des **opportunités de ses partenaires** (stages, emplois, formations).

Les anciens participants ont besoin :

- de **retrouver leur réseau** et de voir qui a suivi quelles formations ;
- d'échanger dans des **espaces par formation** et dans un **fil commun** ;
- de **recevoir les opportunités** correspondant à leurs formations ;
- de **trouver les supports et le calendrier** de leur formation ;
- de **contacter en privé** d'autres membres, sans que leur téléphone soit public.

### 2.2 Ce que nous retenons de Skool

Skool est une plateforme de communautés en ligne. Nous nous en inspirons pour l'organisation, pas pour toutes ses fonctions.

**Ce que nous gardons (y compris les écrans mobiles fournis par le client) :**

- une **page d'accueil de communauté** avec le nombre de membres, le nombre de personnes **en ligne**, les administrateurs et une présentation ;
- des **groupes de formation** (un groupe par formation, comme les communautés Skool) avec des onglets : **Community (fil)**, **Classroom**, **Calendar**, **Members**, **About** (voir capture `04-skool-communaute-ia-classroom-interne.jpeg`) ;
- des **publications** avec titre et texte, catégories, médias (image, vidéo, fichier, lien), **sondages**, commentaires, likes et **épinglage** des posts importants ;
- des **catégories prédéfinies** par l'administrateur, avec possibilité de réserver certaines catégories aux administrateurs/modérateurs ;
- une **checklist d'accueil « Welcome! Start here »** pour guider les nouveaux participants ;
- des **règles de groupe** affichées et un bouton de **signalement** ;
- une **page À propos** par groupe : description, image de couverture, image de présentation ou vidéo (par lien externe), galerie d'images, membres et modérateurs ;
- un espace **Classroom** pour les supports de formation ;
- un **calendrier** avec événements et échéances, vues mois et liste, bouton « Aujourd'hui », et **bannière du prochain événement** dans le fil ;
- un **annuaire des membres** avec filtres **Membres / Modérateurs / Administrateurs / En ligne** et fiches profil (avatar, bio, formations, statut en ligne, date d'inscription, contributions, bouton **Chat**) ;
- un **profil personnel** : modification du profil, formations/groupes, contributions ; sans Follow/Followers ni points ;
- une **messagerie** avec liste des conversations, messages non lus, point « en ligne », « tout marquer comme lu » ;
- des **notifications** avec compteur non lu, « tout marquer comme lu » et filtres simples ;
- des **rôles** : administrateur, modérateur, membre.

**Ce que nous ne reprenons pas :**

- la découverte publique de communautés et les inscriptions libres ;
- les abonnements payants et l'affiliation ;
- les points, niveaux, classements et activité quotidienne (gamification) ;
- les questions d'adhésion et les messages automatiques (AutoDM) ;
- les cours en ligne complets avec quiz et certificats ;
- l'hébergement de lives vidéo ;
- le blocage d'un membre par un autre membre ;
- le **nom d'utilisateur public (@handle)** : le nom et le prénom suffisent, même en cas d'homonymie ; l'e-mail reste unique pour la connexion ;
- le **suivi entre membres (Follow / Followers)** ;
- la **barre de recherche globale ou par groupe** en v1 : les filtres simples des listes suffisent ;
- la **carte des membres (Map)**, le **classement (Leaderboards)** et la **création de communautés par les membres**.

**Captures disponibles :**

- `captures/01-skool-decouverte-communautes.jpeg` : page publique de découverte des communautés et catégories.
- `captures/02-skool-page-communaute-bizos.jpeg` : page publique d'une communauté (présentation, membres, administrateurs).
- `captures/03-skool-centre-aide-fonctionnalites.jpeg` : centre d'aide Skool et liste de fonctions (règles, signalement, blocage, etc.).
- `captures/04-skool-communaute-ia-classroom-interne.jpeg` : aperçu de l'intérieur d'une communauté (onglets Community, Classroom, Calendar, Members, About).
- `captures/05-skool-communaute-ia-publique.jpeg` : page publique de la communauté « Communauté IA ».
- `captures/06-mobile-IMG_*.png` : 13 captures mobiles fournies par le client le 23 décembre 2026 (notifications, chats, annuaire, profils, composer de publication, calendrier, fil mobile).

> **Accès Skool :** la communauté `skool.com/intelligenceartificielle` est **privée** ; le lien `/feed` redirige vers la page de connexion. Le client a fourni les captures des écrans internes mobiles, qui servent désormais de référence visuelle pour la version 1. Aucun accès de démonstration supplémentaire n'est nécessaire.

### 2.3 Les principes directeurs

1. **Privé par défaut** : seuls les participants inscrits par l'ODC et les comptes autorisés accèdent à la plateforme.
2. **Simple et mobile d'abord** : la majorité des participants utilisent un téléphone, parfois avec une connexion limitée. L'interface doit être légère, rapide et en français.
3. **Pas de surcharge** : chaque écran doit avoir un objectif clair. Les fonctions non prêtes sont visibles mais marquées « Bientôt » ou « Bêta ».
4. **Confiance et sécurité** : les données personnelles (téléphone, e-mail) ne sont jamais publiques ; les contenus peuvent être signalés ; les actions d'administration sont tracées.
5. **Un outil pour l'ODC, pas une copie de Skool** : pas de paiement, pas de classement, pas de découverte publique.

---

## 3. Décisions validées avec le client

| Sujet | Décision retenue | Conséquence concrète |
|---|---|---|
| **Téléphone** | Obligatoire, unique, privé | Ajouté au formulaire d'inscription. Jamais visible dans l'annuaire, le profil public, les publications ou les journaux. |
| **Nouveau flux d'inscription** | L'administrateur choisit la formation cible et le statut, génère un lien et l'envoie par e-mail. Le participant crée son mot de passe et saisit ses informations personnelles. | Le participant saisit lui-même son e-mail dans le formulaire. Un lien peut servir à plusieurs participants d'une même campagne (avec limite et expiration). |
| **Autre formation plus tard** | Le participant déjà inscrit fait une **demande** pour rejoindre une autre formation, comme sur Skool. | L'administrateur accepte ou refuse. Si accepté, le participant est ajouté à la formation et à son groupe, sans créer un second compte. |
| **Plusieurs formations** | Un participant peut être inscrit à plusieurs formations, toutes visibles. | Son espace affiche toutes ses formations et il voit les publications de tous ses groupes dans le fil global. |
| **Nom affiché / identifiant** | **Pas de nom d'utilisateur public (@handle)**. On affiche nom + prénom, même en cas d'homonymie. L'e-mail reste unique et sert à la connexion. | Aucune colonne « nom d'utilisateur » en base ; seules les contraintes d'unicité e-mail et téléphone sont conservées. |
| **Un groupe par formation** | Confirmé : chaque formation a son groupe, comme une communauté Skool (« Full Stack 2026 », « Data 2025 »…). | Un participant est ajouté automatiquement au groupe de sa formation ; l'admin bascule de groupe en groupe ; le fil global regroupe les publications de mes groupes. |
| **Organisation des fils** | Un **fil principal global** avec les messages de tous les groupes, et **un fil par groupe** comme sur Skool. | La page d'accueil montre le fil global ; chaque groupe a son propre fil. |
| **Onglets d'un groupe** | Comme Skool : Fil, Classroom, Calendrier, Membres, À propos (et Opportunités est accessible comme section principale). | La navigation reprend les onglets de Skool adaptés en français. |
| **Page À propos d'un groupe** | Oui, comme Skool : description, image de couverture, vidéo de présentation par lien externe **ou** image de présentation, galerie d'images, nombre de membres, membres en ligne, administrateurs et modérateurs. | L'admin gère la page À propos de chaque groupe ; les membres la consultent. |
| **Catégories** | Prédéfinies par l'administrateur, avec restriction possible (membres / administrateurs / modérateurs), comme Skool. | Les catégories servent à filtrer les publications ; certaines catégories sont réservées aux annonces officielles. |
| **Sondages** | Oui, dans les publications : question + options, un vote par membre, résultats affichés après vote. | Ajoutés au composer d'une publication ; visibles dans le fil et sur mobile. |
| **Checklist d'accueil** | Oui, « Welcome! Start here » : quelques tâches simples à cocher ou validées automatiquement (profil complété, règles lues, premier post/commentaire, agenda consulté). | Affichée en haut du fil pour les nouveaux membres ; configurable par l'admin (phase 2). |
| **Épinglage** | Oui, les posts importants peuvent être épinglés en haut d'un fil. | Réservé aux administrateurs et modérateurs dans leur groupe. |
| **Recherche** | Pas de barre de recherche globale ni par groupe en v1. | Les listes utilisent des filtres simples (catégories du fil, type/formation/statut des opportunités, Membres/Modérateurs/Administrateurs/En ligne de l'annuaire). |
| **Follow / Followers** | Retiré : pas d'abonnement entre membres. | Pas de compteurs Followers/Following ; le profil montre les formations et les contributions dans les groupes communs. |
| **Annuaire et profils** | Annuaire avec filtres **Membres / Modérateurs / Administrateurs / En ligne** ; fiche membre : avatar, nom, prénom, bio, formations, statut en ligne, date d'inscription, bouton **Chat**. Profil personnel modifiable (avatar, bio, nom/prénom, téléphone). | Téléphone et e-mail jamais visibles. Les modérateurs apparaissent sous « Modérateurs », pas sous « Administrateurs ». |
| **Règles et signalements** | Oui, les règles sont affichées et les membres peuvent signaler un contenu ou un membre. **Pas de blocage.** | Une file de signalements permet à l'administrateur (ou au modérateur concerné) de masquer un contenu et d'avertir. |
| **Rôle modérateur** | Oui, pour les formateurs externes qui interviennent sur un module. Ils n'ont pas besoin d'être inscrits comme participants. | Compte léger et temporaire, rattaché à un groupe/module. Il peut publier, commenter et gérer les ressources de son module. Il apparaît dans le filtre « Modérateurs ». |
| **Opportunités** | Publiées **uniquement par l'ODC** (les partenaires n'ont pas de compte). | Filtres par type, formation et statut (pour l'admin). Pas de recherche libre en v1. |
| **Candidature** | **Supprimer** la candidature directe. | L'opportunité affiche un **PDF** (fiche de poste ou formulaire), un **lien externe** ou une **adresse e-mail**. Le participant postule en dehors de la plateforme. |
| **Mention d'expiration** | En français : **« Clôturée »** (ou « Expirée ») quand la date limite est dépassée ou que l'ODC a clôturé l'offre. | Plus de terme anglais « Close ». |
| **Calendrier / événements / live** | Oui. Les lives sont uniquement des **liens externes**. Les formations sont surtout en présentiel, avec agenda prédéfini et devoirs programmés. Vues **mois** et **liste**, bouton « Aujourd'hui ». | L'administrateur peut modifier l'agenda à tout moment ; les participants sont prévenus des changements. |
| **Bannière du prochain événement** | Oui, dans le fil : prochain événement à venir avec son horaire et son lien. | Aide à garder un œil sur ce qui suit ; masquée s'il n'y a aucun événement à venir. |
| **Classroom** | Uniquement des **ressources de formation** (supports, documents, liens). | Pas de cours en ligne complet, pas de quiz, pas de notes, pas de certificats dans la plateforme. |
| **Messagerie privée** | Chat interne en **bêta** (décision de la session principale). WhatsApp : pour plus tard, affiché « Bientôt ». | Le téléphone reste privé. Le chat interne est réservé aux échanges 1 à 1 ; liste des conversations avec non lus, point en ligne et « tout marquer comme lu ». |
| **Auto-suspension / suppression** | Oui : le participant peut suspendre son compte ou demander sa suppression complète. | La suspension est réversible ; la suppression efface les données personnelles après confirmation. |
| **Notifications** | Nouvelles opportunités selon les formations, publications (optionnelles), événements, messages. | Cloche avec compteur non lu, « tout marquer comme lu », filtres simples (Tout, Publications, Commentaires/mentions, Opportunités, Événements) ; préférences par participant ; pas d'e-mail à chaque publication par défaut. |
| **Recrutement / formulaire intégré** | Fonctionnalité secondaire à faire plus tard : un lien unique sert de formulaire et d'accès, validation automatique, ajout automatique au groupe. | Affiché « Bientôt » ; ne bloque pas la première version. |
| **Import CSV/XLSX** | Secondaire. Le code déjà développé est conservé en réserve, sans priorité pour la démo. | Utile plus tard pour inscrire beaucoup de participants d'un coup. |
| **Déclaration de formation + attestation** | **Retirée** du périmètre (voir justification au 4.8). | Les écrans et endpoints correspondants sont masqués/retirés ; les tables existantes restent en place sans être supprimées. |
| **Fonctions hors périmètre** | Les fonctions écartées sont simplement citées dans « Retiré » avec leur justification. | Pas de gamification (points, niveaux, classements), pas de questions d'adhésion/AutoDM, pas de découverte publique, pas de paiement/affiliation, pas de blocage, pas d'hébergement de live, pas de Follow/Followers, pas de nom d'utilisateur (@handle), pas de recherche globale/par groupe. |

---

## 4. Fonctionnalités retenues et priorités (MoSCoW adapté)

### 4.1 Comment lire les priorités

- **Indispensable (Must)** : doit être présent dans la version 1 finale. La colonne « Phase » dit si c'est prêt pour la première démo ou pour la phase suivante.
- **Recommandé (Should)** : important pour une version complète, mais peut être montré en « Bêta » ou « En cours » à la première démo.
- **Souhaitable (Could)** : utile mais secondaire ; on l'affiche « Bientôt » et on le développe après validation.
- **Retiré** : hors périmètre de cette version, avec justification.
- **Effort estimé** : S = quelques jours, M = environ une semaine, L = deux semaines ou plus pour un développeur (indicatif).
- **Badge à la 1re démo** : ce que l'interface affiche au moment de la première présentation à l'ODC.

> La colonne « Badge » correspond à la **première démo**. Une fonction de phase 2 ou 3 sera « Bientôt » ou « Bêta » ce jour-là, puis passera à « Disponible » une fois terminée.

### 4.2 Comptes, accès et profil

| Fonctionnalité | Priorité | Phase | Badge 1re démo | Effort | Précisions |
|---|---|---|---|---|---|
| Compte privé, connexion, mot de passe oublié, blocage après 5 échecs | Indispensable | 0 | Disponible | S | Déjà prévu dans la partie sécurité (Isabelle). Seuls les comptes actifs se connectent. **Pas de nom d'utilisateur public (@handle)** : l'e-mail reste unique pour la connexion ; affichage nom + prénom, homonymes acceptés. |
| Inscription par lien généré par l'admin (formation + statut) | Indispensable | 1 | Disponible | M | Le participant saisit nom, prénom, e-mail, téléphone et mot de passe. Le lien expire et peut être révoqué. |
| Téléphone obligatoire, unique et privé | Indispensable | 1 | Disponible | S | Contrôle du format, unicité, stockage protégé, jamais renvoyé dans les réponses publiques. |
| Demande pour rejoindre une autre formation | Indispensable | 1 | Disponible | M | Depuis son espace : choix de la formation, envoi de la demande, validation par l'administrateur, ajout automatique au groupe. |
| Gestion des participants par l'admin | Indispensable | 0–1 | Disponible | S | Liste paginée, filtres par formation et statut, activation/suspension, réinitialisation du mot de passe, renvoi d'invitation. |
| Annuaire des participants | Indispensable | 1 | Disponible | M | Filtres **Membres / Modérateurs / Administrateurs / En ligne** (et par formation). Nom, prénom, bio, formations, statut en ligne, date d'inscription, rôle. Téléphone et e-mail non visibles. **Pas de barre de recherche.** |
| Profil public d'un membre | Indispensable | 1 | Disponible | M | Avatar, nom, prénom, bio, formations/groupes, statut en ligne, date d'inscription, contributions (publications/commentaires dans les groupes communs), bouton **Chat**. Pas de Followers/Following, téléphone ni e-mail. |
| Profil personnel (avatar, bio, nom/prénom, téléphone masqué) | Indispensable | 1 | Disponible | S | Modification de l'avatar, de la bio, du nom et du prénom ; téléphone modifiable sous contrôle d'unicité. |
| Auto-suspension du compte | Recommandé | 2 | Bientôt | S | Le participant suspend son compte et se déconnecte ; réactivation par l'admin ou par un lien sécurisé. |
| Demande de suppression complète | Recommandé | 2 | Bientôt | M | Confirmation, délai de 30 jours, anonymisation des contenus, suppression des données personnelles. |
| Rôle modérateur / formateur léger | Recommandé | 2 | Bientôt | M | Compte créé par l'admin, temporaire, rattaché à un ou plusieurs groupes/modules. Pas compté comme participant ; apparaît dans le filtre **Modérateurs** (et non Administrateurs) et dans À propos. |
| Import CSV/XLSX en masse | Souhaitable | 3 | Bientôt | S | Déjà développé côté lecture/import ; l'interface et les tests de charge sont reportés. |
| Comptes partenaires recruteurs | Retiré | — | — | — | L'ODC publie elle-même toutes les opportunités. |
| Nom d'utilisateur public (@handle) | Retiré | — | — | — | Pas nécessaire : nom + prénom suffisent, même en cas d'homonymie ; l'e-mail reste unique pour la connexion. |
| Follow / Followers | Retiré | — | — | — | Pas d'abonnement entre membres ; le profil montre les formations et les contributions. |

### 4.3 Groupes et communauté

| Fonctionnalité | Priorité | Phase | Badge 1re démo | Effort | Précisions |
|---|---|---|---|---|---|
| Groupes de formation | Indispensable | 1 | Disponible | M | Un espace par formation, comme une communauté Skool, avec description, règles, membres, modérateurs, image de couverture, vidéo de présentation par lien externe **ou** image de présentation, et galerie. |
| Page À propos du groupe (description, image ou vidéo, galerie, membres) | Indispensable | 1 | Disponible | M | L'admin gère la présentation : image de couverture, image de présentation ou vidéo par lien externe, galerie (ex. 6 images max), description ; affiche membres, en ligne, administrateurs et modérateurs. |
| Nombre de membres et membres en ligne | Indispensable | 1 | Disponible | S | Compteur de membres actifs et nombre de personnes en ligne (actives dans les 5 dernières minutes) sur la carte du groupe, dans À propos et l'annuaire. |
| Onglets d'un groupe : Fil, Classroom, Calendrier, Membres, À propos | Indispensable | 1–2 | Disponible / Bientôt selon l'onglet | M | Le Fil, les Membres et À propos sont prêts en phase 1 ; Classroom et Calendrier en phase 2. |
| Fil global + fil par groupe | Indispensable | 1 | Disponible | L | Le fil global agrège les publications de mes groupes et les annonces ODC. |
| Publications : titre + texte, image, lien, fichier, vidéo | Indispensable | 1 | Disponible | L | Composer avec catégorie obligatoire ; vidéo acceptée par lien externe ou petit MP4 (limite à définir, par exemple 30 Mo). |
| Sondages dans les publications | Recommandé | 2 | Bientôt | S | Question + 2 à 5 options ; un vote par membre ; résultats visibles après vote ; membre du groupe uniquement. |
| Checklist d'accueil « Welcome! Start here » | Recommandé | 2 | Bientôt | S | Tâches simples : profil complété, règles lues, premier post/commentaire, agenda consulté ; configurable par l'admin ; progression par participant. |
| Bannière du prochain événement dans le fil | Recommandé | 2 | Bientôt | S | Affiche le prochain événement à venir de mes groupes (horaire + lien) ; masquée si aucun événement. |
| Catégories prédéfinies par l'admin + filtres + restrictions | Indispensable | 1 | Disponible | M | Catégories communes à la plateforme ; certaines réservées aux administrateurs/modérateurs. |
| Commentaires et likes | Indispensable | 1 | Disponible | M | Un like par membre et par publication. |
| Épinglage des publications importantes | Indispensable | 1 | Disponible | S | En haut du fil du groupe ; épinglage global réservé à l'admin. |
| Règles du groupe affichées | Indispensable | 1 | Disponible | S | Dans l'onglet À propos et au moment de rejoindre un groupe. |
| Signalement de contenu ou de membre (sans blocage) | Indispensable | 1–2 | Disponible | M | Bouton sur publication, commentaire et profil ; file de traitement admin/modérateur. |
| Notifications de nouvelles publications | Recommandé | 2 | Bientôt | M | Optionnelles, par groupe, avec résumé pour éviter les e-mails trop fréquents ; filtrées dans la cloche. |
| Messagerie interne privée 1 à 1 | Recommandé | 3 | Bêta | L | Liste des conversations (dernier message, non lus, point en ligne), « tout marquer comme lu » ; pas de pièce jointe en v1 ; signalement possible ; pas de blocage ; pas de recherche. |
| Bouton WhatsApp privé | Souhaitable | 3 | Bientôt | S | Ouvre une conversation WhatsApp via un lien `wa.me` sans afficher le numéro dans l'annuaire. |
| Bloquer un membre | Retiré | — | — | — | Le signalement suffit ; pas de blocage individuel. |
| Recherche globale / par groupe | Retiré | — | — | — | Non demandée pour la v1 : les filtres simples des listes suffisent. |
| Gamification, questions d'adhésion, AutoDM | Retiré | — | — | — | Non pertinents pour l'ODC (points, niveaux, classements, activité absents). |

### 4.4 Opportunités

| Fonctionnalité | Priorité | Phase | Badge 1re démo | Effort | Précisions |
|---|---|---|---|---|---|
| Page Opportunités avec filtres | Indispensable | 1 | Disponible | M | Filtres : type (stage, emploi, formation, autre), formation ; statut pour l'admin. Pas de recherche libre en v1. |
| Fiche opportunité avec PDF et lien externe/e-mail | Indispensable | 1 | Disponible | M | Un PDF joint (10 Mo max) + un lien ou une adresse e-mail. |
| Mention française « Clôturée » / « Expirée » | Indispensable | 1 | Disponible | S | Affichée dès que la date limite est dépassée ou que l'admin a clôturé l'offre. |
| Publication et gestion par l'ODC uniquement | Indispensable | 1 | Disponible | S | Aucun compte partenaire. |
| Notifications des nouvelles offres selon les formations validées | Indispensable | 1 | Disponible | S | Déjà prévu par l'équipe (Paré/Barry). |
| Favoris + rappel 24 h avant la date limite | Recommandé | 1 | Disponible | S | Déjà développé ; à conserver. |
| Postuler directement / suivi des candidatures | Retiré | — | — | — | Le participant postule via le PDF, le lien ou l'e-mail. Les tables existantes restent dormantes. |

### 4.5 Formation : Classroom et calendrier

| Fonctionnalité | Priorité | Phase | Badge 1re démo | Effort | Précisions |
|---|---|---|---|---|---|
| Classroom : ressources par module (documents, liens, supports) | Indispensable | 2 | Bientôt | M | Organisé en modules (ex. Frontend, Backend, Softskills). Le modérateur gère les ressources de son module. |
| Calendrier : sessions présentiel, liens live externes, devoirs/échéances | Indispensable | 2 | Bientôt | M | Vues **mois** et **liste**, bouton « Aujourd'hui » ; événement avec horaire et lien externe ; agenda prédéfini dès le premier jour. |
| Modification de l'agenda à tout moment par l'admin/modérateur | Indispensable | 2 | Bientôt | S | Les participants voient la mise à jour et reçoivent un rappel. |
| Rappels d'événements et de devoirs | Recommandé | 2 | Bientôt | S | Notification dans la plateforme + e-mail, selon les préférences. |
| Déclaration de formation + attestation + vérification admin | Retiré | — | — | — | Voir justification ci-dessous. |
| Cours en ligne complet, quiz, notes, certificats intégrés, hébergement de live | Retiré | — | — | — | Le Classroom ne contient que des ressources ; les lives sont des liens externes. |

### 4.6 Recrutement et notifications

| Fonctionnalité | Priorité | Phase | Badge 1re démo | Effort | Précisions |
|---|---|---|---|---|---|
| Lien de recrutement unique : formulaire + accès, validation automatique, ajout automatique au groupe | Souhaitable | 3 | Bientôt | M | Fonctionnalité secondaire, à développer après la première version. |
| Notifications dans la plateforme + e-mail + préférences | Recommandé | 2 | Bientôt | M | Cloche de notifications, compteur non lu, **« tout marquer comme lu »**, filtres simples (Tout, Publications, Commentaires/mentions, Opportunités, Événements), préférences par type. |
| Notifications push navigateur | Souhaitable | 3 | Bientôt | M | Via Firebase Cloud Messaging (gratuit), plus tard. |
| Paiements, abonnements, affiliation, découverte publique, application mobile native | Retiré | — | — | — | Le site web adapté mobile suffit. |

### 4.7 Récapitulatif de la stratégie de présentation

| Badge affiché | Signification pour l'ODC | Règle à respecter |
|---|---|---|
| **Disponible** | La fonction est prête et testée. | On peut la montrer en direct. |
| **Bêta** | La fonction marche mais avec des limites connues. | On montre le parcours principal et on annonce les limites. |
| **Bientôt** | La fonction est prévue mais pas encore développée. | L'entrée est visible, cliquable, et explique « Bientôt disponible » ; aucun bouton cassé. |
| **En cours** | Même idée que « Bientôt », pour les développements déjà commencés. | L'équipe peut dire ce qui est en cours. |

**À la première démo**, on montre donc toute la navigation (y compris Classroom, Calendrier, chat, recrutement) pour que l'ODC visualise le produit final, mais seules les fonctions de la phase 1 sont réellement utilisables ; les autres affichent un message clair.

### 4.8 Justification des fonctionnalités retirées

- **Déclaration de formation par le participant + attestation + vérification administrateur** : le parcours est complexe (dépôt de fichier, validation, refus, e-mail) pour peu de valeur, car l'ODC sait déjà quelles formations elle a organisées. La nouvelle demande de rejoindre une formation, validée par l'administrateur, couvre le besoin simplement. Les tables `parcours`, `periode_parcours` et `attestation` existantes restent en base ; on masque les écrans et endpoints. La tâche 5 de Jean-Jacques n'est plus nécessaire.
- **Candidature directe et suivi interne des candidatures** : le client a confirmé qu'on retire la candidature directe. Les partenaires recrutent souvent avec un PDF ou leur propre site. On garde donc le PDF et le lien externe, sans formulaire intégré.
- **Gamification (points, niveaux, classement, activité)** : aucun lien avec l'objectif professionnel de l'ODC.
- **Questions d'adhésion et AutoDM** : l'inscription est contrôlée par l'ODC ; pas besoin d'un questionnaire automatique.
- **Découverte publique, paiements, affiliation** : ODC CONNECT est un espace privé et gratuit pour les anciens participants.
- **Blocage d'un membre** : le signalement et la modération suffisent ; le blocage ajouterait une gestion complexe.
- **Nom d'utilisateur public (@handle)** : le client a confirmé que nom + prénom suffisent, même en cas d'homonymie ; l'e-mail reste unique pour la connexion. Aucune colonne dédiée n'est ajoutée.
- **Follow / Followers** : retiré à la demande du client ; le profil montre les formations et les contributions dans les groupes communs.
- **Barre de recherche globale ou par groupe** : non demandée pour la v1 ; les filtres simples (catégories, opportunités, annuaire) suffisent. Un moteur de recherche pourra être étudié plus tard si le besoin apparaît.
- **Hébergement de live et cours en ligne complets** : les formations sont surtout en présentiel ; les lives sont partagés par lien externe ; le Classroom ne stocke que des ressources.

---

## 5. Comment ça marchera concrètement

### 5.1 Inscription et parcours d'un participant

**Première inscription :**

1. L'administrateur crée un **lien d'inscription** en choisissant la formation cible et le statut de la formation (par exemple « En cours »).
2. Il peut fixer une date d'expiration et un nombre maximum d'utilisations (ou créer un lien individuel à usage unique).
3. Il envoie ce lien par e-mail à la personne ou à la liste concernée.
4. Le participant ouvre le lien, remplit : nom, prénom, e-mail, téléphone, mot de passe.
5. La plateforme vérifie que l'e-mail et le téléphone ne sont pas déjà utilisés. Si l'e-mail existe déjà, elle propose de se connecter ou d'envoyer une demande pour cette formation plutôt que de créer un doublon.
6. Le compte est créé, le participant est ajouté à la formation et à son groupe, et il peut se connecter.

**Nom affiché :** il n'y a **pas de nom d'utilisateur public (@handle)**. Le participant est affiché par son **nom et son prénom** ; deux personnes peuvent porter le même nom (aucune contrainte d'unicité sur le nom). L'**e-mail reste unique** et sert d'identifiant de connexion.

**Deuxième formation, plus tard :**

1. Depuis son espace, le participant voit les formations disponibles et clique sur « Demander à rejoindre ».
2. L'administrateur reçoit la demande, l'accepte ou la refuse (avec un motif facultatif).
3. Si elle est acceptée, le participant est ajouté au groupe de la formation et voit ses publications, ressources et événements. Aucun second compte n'est créé.

**Compte :** statuts « Invitation envoyée », « Actif », « Suspendu/Inactif ». Seul un compte actif peut se connecter. L'administrateur peut suspendre, réactiver, réinitialiser le mot de passe ou renvoyer un lien.

### 5.2 Groupes, fils et publications

- **Fil global** : à la connexion, le participant voit un fil qui rassemble les publications de tous ses groupes, plus les annonces officielles de l'ODC. Il peut filtrer par groupe ou par catégorie. **Pas de barre de recherche** en v1.
- **Groupe de formation** : chaque formation a son espace (comme une communauté Skool) avec les onglets **Fil**, **Classroom**, **Calendrier**, **Membres** et **À propos**. Le participant bascule entre ses groupes (ex. « Full Stack 2026 », « Data 2025 ») comme entre les communautés Skool. Sur mobile, la navigation inférieure reprend *Accueil / Chat / Notifications / Profil*.
- **Publier** : un participant publie dans l'un de ses groupes. Le composer propose un **titre**, un **texte**, une **catégorie obligatoire** (sauf catégories réservées), et éventuellement une **image**, une **vidéo**, un **fichier**, un **lien** ou un **sondage**.
- **Sondages** : une publication peut contenir une question et 2 à 5 options ; un seul vote par membre ; les résultats s'affichent après le vote ; seuls les membres du groupe peuvent voter.
- **Checklist d'accueil** : en haut du fil, un encart « Welcome! Start here » présente quelques tâches simples (profil complété, règles lues, premier post/commentaire, agenda consulté) ; chaque participant coche sa progression.
- **Bannière du prochain événement** : une bannière dans le fil signale le prochain événement à venir de ses groupes avec l'horaire et le lien externe ; elle disparaît s'il n'y a rien à venir.
- **Page À propos** : description du groupe, image de couverture, vidéo de présentation par lien externe **ou** image de présentation, galerie d'images, nombre de membres, membres en ligne, administrateurs et modérateurs, règles.
- **Catégories** : l'administrateur crée la liste (par exemple « Annonces officielles », « Entraide », « Projets », « Ressources »). Il peut réserver une catégorie aux administrateurs/modérateurs.
- **Épingler** : l'administrateur ou le modérateur du groupe épingle un post important en haut du fil.
- **Interagir** : les membres commentent et aiment les publications.
- **Signaler** : tout membre peut signaler une publication, un commentaire ou un membre. L'administrateur (ou le modérateur compétent) voit le signalement, peut masquer le contenu et clôturer le signalement. Il n'y a pas de blocage entre membres.
- **Règles** : les règles du groupe sont visibles dans « À propos ». L'administrateur peut les modifier à tout moment.

### 5.3 Opportunités

- La page **Opportunités** est accessible depuis le menu principal, sur le modèle des sections de Skool.
- **Filtres** : type (stage, emploi, formation, autre), formation ciblée ; l'administrateur peut aussi filtrer par statut et voir les offres clôturées ou expirées. Pas de recherche libre en v1.
- **Fiche** : titre, organisation, type, description, compétences requises, formations ciblées, dates, statut.
- **Candidature** : un **PDF** téléchargeable (fiche de poste ou formulaire), un **lien externe** et/ou une **adresse e-mail**. Le participant postule en dehors de la plateforme.
- **Statut** : une offre dont la date limite est dépassée n'est plus ouverte. Elle affiche clairement **« Clôturée »** ou **« Expirée »** en français, y compris dans les favoris.
- **Qui publie ?** Uniquement l'administrateur ODC. Les partenaires n'ont pas de compte.

### 5.4 Classroom, calendrier et agenda

- **Classroom** : chaque groupe a des **modules** (exemple : Frontend, Backend, Softskills). Chaque module contient des ressources : documents (PDF, présentation, tableur), liens externes (vidéo, article, outil). L'administrateur ou le modérateur du module peut ajouter, modifier, supprimer et réordonner les ressources.
- **Calendrier** : événements de trois types au minimum : session en présentiel (avec lieu), session en ligne (avec lien externe uniquement), devoir/échéance (date limite). L'agenda est prédéfini dès le premier jour. Comme sur les captures Skool : **vue mois** (points sur les jours d'événements) et **vue liste**, bouton « Aujourd'hui » ; chaque événement affiche l'horaire et le lien externe.
- **Bannière du prochain événement** : le fil affiche le prochain événement à venir des groupes du participant (horaire + lien) pour garder un œil sur ce qui suit.
- **Modification** : l'administrateur (ou le modérateur de son groupe/module) peut modifier ou annuler un événement à tout moment. Les participants voient la nouvelle version et reçoivent un rappel.
- **Pas de cours complet** : pas de vidéo hébergée obligatoire, pas de quiz, pas de note, pas de certificat dans la plateforme.

### 5.5 Rôles et modération

| Rôle | Ce qu'il peut faire | Ce qu'il ne peut pas faire |
|---|---|---|
| **Administrateur ODC** | Tout : comptes, liens d'inscription, groupes, catégories, publications globales, opportunités, ressources, calendrier, signalements, statistiques. | Rien n'est masqué, mais ses actions sensibles sont tracées. |
| **Participant** | Voir son fil global et ses groupes, publier/commenter/aimer, créer et voter aux sondages dans ses groupes, cocher sa checklist d'accueil, consulter l'annuaire et les profils publics, signaler, consulter les opportunités, ressources et calendrier, gérer son profil (avatar, bio), demander une autre formation, suspendre/supprimer son compte. | Publier des opportunités, créer des groupes/catégories, voir les téléphones/e-mails des autres, bloquer un membre. |
| **Modérateur / formateur** | Compte léger et temporaire, rattaché à un groupe et/ou module : publier et commenter dans son groupe, voter aux sondages, gérer les ressources de son module, créer/modifier les événements de son module, traiter les signalements de son groupe. Apparaît dans le filtre « Modérateurs » de l'annuaire. | Voir les numéros de téléphone, publier des opportunités, gérer les comptes, agir en dehors de son groupe/module. |

Le modérateur n'est **pas un participant** au sens statistique : il n'est pas compté dans les statistiques de participation. Il **apparaît dans l'annuaire sous le filtre « Modérateurs »** (distinct de « Administrateurs ») et dans « À propos » comme formateur. Son accès peut avoir une date de fin.

**Annuaire (Membres) :** filtres **Membres / Modérateurs / Administrateurs / En ligne** et filtre par formation. Chaque fiche affiche l'avatar, le nom, le prénom, la bio, les formations/groupes, le statut en ligne, la date d'inscription, les contributions visibles dans les groupes communs et un bouton **Chat**. Téléphone et e-mail ne sont jamais affichés. Aucune barre de recherche en v1.

### 5.6 Messagerie privée et WhatsApp

- **Chat interne (bêta)** : conversation privée 1 à 1 entre deux membres. Liste des conversations avec avatar, point vert « en ligne », aperçu du dernier message, date, nombre de messages non lus ; bouton « tout marquer comme lu ». Historique simple, possibilité de signaler un message. Pas de pièce jointe ni de groupe de discussion en v1. Pas de blocage. Pas de recherche de conversation en v1 (on démarre une conversation depuis la fiche membre).
- **WhatsApp (bientôt)** : bouton « Contacter sur WhatsApp » qui ouvre une conversation via un lien officiel `wa.me`. Le numéro n'est **jamais affiché** dans l'annuaire, le profil public ou les réponses de l'API. Il est récupéré côté serveur au moment du clic.
- **Limite à connaître** : dès qu'une personne écrit sur WhatsApp, WhatsApp affiche naturellement son propre numéro au destinataire. La promesse « numéro privé » signifie qu'il n'est pas visible par les autres membres avant la mise en contact.

### 5.7 Profil, confidentialité et suppression

- Le participant voit son **profil personnel** : avatar, nom, prénom, bio, e-mail, téléphone (masqué), formations/groupes, statut, paramètres de notifications. Il peut modifier son avatar, sa bio, son nom/prénom, son téléphone (sous contrôle d'unicité) et son mot de passe. Pas de points, niveaux, Followers ni Following.
- Il voit le **profil public d'un autre membre** : avatar, nom, prénom, bio, formations/groupes, statut en ligne, date d'inscription, contributions (publications/commentaires dans les groupes communs) et bouton **Chat**. Jamais l'e-mail ni le téléphone.
- **Auto-suspension** : il suspend son compte ; il est déconnecté et ne peut plus se connecter. L'administrateur (ou un lien de réactivation) peut le réactiver.
- **Suppression complète** : il en fait la demande, confirme avec son mot de passe, puis un délai de 30 jours s'applique (modifiable) avant anonymisation. Ses publications peuvent rester sans son identité ou être supprimées selon la politique retenue. Les données personnelles (e-mail, téléphone, nom) sont effacées.

---

## 6. Points à clarifier : hypothèses de travail proposées

> Pour ne pas bloquer le développement, voici les hypothèses que Claude peut appliquer par défaut. Le chef de projet peut les modifier ; il suffit de répondre « oui » ou de corriger le point concerné.

| # | Sujet | Hypothèse proposée | Si le chef de projet préfère autre chose |
|---|---|---|---|
| 1 | Groupe = formation | Un groupe par formation. Un groupe peut être créé sans formation pour des annonces générales. | On pourra créer plusieurs groupes par formation (promotions) plus tard : le modèle le permet. |
| 2 | Fil global | Publications de tous mes groupes + annonces officielles ODC. | Si « tous les groupes » est voulu, il suffit d'élargir la requête. |
| 3 | Lien d'inscription | Un lien de campagne réutilisable avec expiration et quota ; option lien individuel à usage unique. | Si l'admin veut saisir l'e-mail et envoyer un lien personnel, le formulaire préremplit l'e-mail. |
| 4 | Demande d'autre formation | Validation par l'administrateur. | On peut ajouter une option « validation automatique » pour certains groupes. |
| 5 | Modérateur | Compte temporaire, rattaché à un groupe/module, visible sous le filtre « Modérateurs » (jamais « Administrateurs ») avec le badge « Formateur ». | On peut aussi le masquer de l'annuaire et ne le montrer que dans « À propos ». |
| 6 | Chat et WhatsApp | Chat interne en bêta ; bouton WhatsApp plus tard. | Si WhatsApp doit être disponible dès la première version, prévoir un jour de plus pour le bouton. |
| 7 | Notifications de publications | Désactivées par défaut ; activables par groupe ; envoi groupé (résumé) pour les groupes actifs. | On peut activer les notifications immédiates pour les annonces officielles seulement. |
| 8 | Suppression de compte | Délai de 30 jours puis anonymisation ; contenu conservé sans nom. | Suppression immédiate ou conservation des publications sous « Membre supprimé ». |
| 9 | Auto-suspension | Le compte suspendu ne peut plus se connecter ; réactivation par l'admin ou par un lien e-mail sécurisé. | On peut permettre la réactivation directement avec le mot de passe. |
| 10 | PDF des opportunités | Un PDF par offre, 10 Mo maximum ; le lien ou l'e-mail reste obligatoire. | Plusieurs PDF ou PDF facultatif si un lien suffit. |
| 11 | Catégories | Catégories communes à toute la plateforme, restrictions par rôle. | Catégories propres à chaque groupe plus tard. |
| 12 | Comptes partenaires | Aucun compte partenaire ; l'ODC publie uniquement. | À revoir seulement si l'ODC change d'avis. |
| 13 | Nom affiché | Pas de nom d'utilisateur public ; affichage nom + prénom, homonymes acceptés ; e-mail unique pour la connexion. | Un identifiant public ne serait ajouté que sur demande explicite. |
| 14 | Recherche | Pas de barre de recherche globale ni par groupe en v1 ; filtres simples dans les listes. | Une recherche plein texte pourra être ajoutée en phase ultérieure si utile. |
| 15 | Modérateurs dans l'annuaire | Les modérateurs apparaissent sous le filtre « Modérateurs », distinct de « Administrateurs ». | On peut aussi les masquer de l'annuaire et ne les montrer que dans À propos. |
| 16 | Statut « en ligne » | Un membre est « en ligne » s'il a été actif dans les 5 dernières minutes ; statut distinct du statut du compte (Actif / Suspendu). | Le délai peut être réglé (2 à 10 minutes) ou désactivé. |
| 17 | Page À propos | L'admin choisit une image de présentation **ou** une vidéo par lien externe ; galerie de 6 images max (5 Mo chacune). | On peut limiter la galerie à 4 images ou ne mettre que l'image de couverture. |
| 18 | Sondages | Question + 2 à 5 options ; un vote par membre, non modifiable ; clôture possible ; résultats visibles après vote. | On peut rendre les résultats visibles avant vote ou permettre un vote multiple. |
| 19 | Checklist d'accueil | Tâches par défaut cochées automatiquement (profil complété, premier post/commentaire, agenda consulté) ou manuellement ; l'admin peut adapter la liste. | On peut utiliser une checklist fixe non modifiable. |
| 20 | Bannière événement | Affiche le prochain événement à venir des groupes du participant ; masquée si aucun. | On peut n'afficher que les événements dans les 7 prochains jours. |

---

## 7. État actuel du projet et écarts à combler

### 7.1 Ce qui existe déjà

- **Socle backend** : Spring Boot 4.1, Java 25, PostgreSQL 18, Flyway, validation, OpenAPI, tests JUnit 5/Mockito/Testcontainers.
- **Base de données** : tables `utilisateur`, `formation`, `offre`, `favori`, `notification`, `parametres_notification`, `jeton` (V1) et `parcours`, `periode_parcours`, `attestation`, `candidature` (V2).
- **Sécurité** : prévue dans la fiche d'Isabelle (Spring Security, JWT, BCrypt, jetons, blocage après 5 échecs). À fusionner dans `develop`.
- **Participants** : tâches 1 à 4 de Jean-Jacques réalisées sur sa branche (gestion des comptes, import CSV/XLSX, inscription avec parcours, formations suivies côté participant). La tâche 5 (vérification admin) n'est pas faite et devient inutile avec le retrait de la déclaration/attestation. La tâche 6 (tests de charge import/attestations) est reportée en priorité basse.
- **Offres, favoris, notifications, candidatures** : le socle (entités, tables, services de favoris/notifications/candidatures, statistiques) existe ; les contrôleurs et services d'offres sont prévus dans la fiche de Barry.
- **E-mails** : contrat `ServiceEmail` et version réelle prévue (Gmail) par Paré.
- **Frontend** : Angular 22 + Tailwind, routes et mises en page provisoires (participant et admin).
- **Déploiement** : Docker Compose, Nginx HTTPS, sauvegarde/restauration documentées (`docs/deploiement.md`, `docs/sauvegarde.md`).

### 7.2 Ce qu'on garde

- Toute la base technique (Spring Boot, PostgreSQL, Flyway, Angular, Tailwind, Docker).
- Comptes, sécurité, invitations, réinitialisation, blocage des échecs.
- Offres, favoris, notifications d'offres, rappels, expiration automatique.
- Modèle `parcours` / `periode_parcours` pour l'historique des formations.
- Import CSV/XLSX en réserve.
- Scripts de sauvegarde et procédure de déploiement.

### 7.3 Ce qu'on adapte

| Sujet | Aujourd'hui | Cible |
|---|---|---|
| Inscription | L'admin crée le compte avec nom, prénom, e-mail, formation, statut. | L'admin génère un lien ; le participant remplit le formulaire avec téléphone et mot de passe. |
| Comptes | Rôles ADMIN/PARTICIPANT ; e-mail unique. | Ajout du rôle léger MODERATEUR, rattaché à un groupe/module, temporaire ; avatar et bio ; présence en ligne ; pas de nom d'utilisateur public. |
| Offres | Champs classiques, contact de candidature. | Ajout d'un PDF joint ; suppression de la candidature directe ; mention française « Clôturée » ; filtres type/formation/statut sans recherche libre. |
| Notifications | Nouvelles offres + rappels. | Ajout des publications, événements, messages ; préférences ; cloche avec **« tout marquer comme lu »** et filtres simples. |
| Communauté | Inexistante. | Groupes, fils global et par groupe, publications (titre + texte), catégories, commentaires, likes, épinglage, **sondages**, **checklist d'accueil**, signalements, règles, ressources, calendrier (mois/liste + **bannière prochain événement**), **page À propos** (image/vidéo + galerie), compteur membres/en ligne, profils publics, annuaire filtres Membres/Modérateurs/Administrateurs/En ligne. |
| Frontend | Routes orientées offres + administration. | Nouvelle navigation proche des captures mobiles Skool : Accueil (fil global), Groupes/Formations (sélecteur de groupe), Opportunités, Calendrier, Classroom, Membres, Profil, Chat (Bêta), Notifications ; barre inférieure mobile Accueil/Chat/Notifications/Profil ; badges « Bientôt » / « Bêta » ; pas de barre de recherche. |

### 7.4 Ce qu'on retire ou met en veille

- **Déclaration de formation / attestation / vérification admin** : masquer les routes `profil/declarer` et `admin/verifications`, retirer les endpoints `POST/PUT/DELETE /moi/parcours` et `/periodes/**` de la vérification, garder `GET /moi/parcours` pour afficher les formations du profil. Les tables V2 restent en place (aucune suppression sans décision d'Eldad).
- **Candidature directe** : masquer `candidatures`, retirer les endpoints de création/suivi de candidature ; garder `GET /offres/{id}/document`.
- **Import CSV/XLSX** : conserver le code, pas d'interface ni de tests de charge prioritaires.
- **Ancienne page « Déclarer une formation » et « Vérifications »** : à retirer du menu.

> **Règle du projet :** aucun membre ne crée ni ne modifie de script Flyway ; toute évolution de base est décrite dans la pull request et réalisée par Eldad. Ne pas toucher non plus `compose.yaml`, `pom.xml`, `application.properties`, `.env.example`, `.github/` sans autorisation explicite.

---

## 8. Feuille de route proposée

Les durées sont indicatives et supposent plusieurs développeurs en parallèle. L'important est **l'ordre** et le fait qu'une tâche = une petite pull request.

### Phase 0 — Stabiliser et préparer (environ 1 semaine)

**Objectif :** avoir une base saine et un modèle de données validé avant d'ajouter la communauté.

- Fusionner dans `develop` la sécurité (Isabelle), les tâches 1 à 4 de Jean-Jacques et le module Offres (Barry) ; vérifier que les tests passent.
- Masquer/retirer les écrans et endpoints de déclaration/attestation et de candidature directe.
- Valider le modèle de données de la communauté (groupes, publications, catégories, ressources, événements, signalements, messages, notifications) avec Eldad, qui rédige la migration.
- Préparer la nouvelle navigation frontend et les composants « badge Bientôt / Bêta ».
- Mettre en place le stockage de fichiers (volume persistant ou stockage compatible S3) et les limites de taille.

**Critère de sortie :** `.\mvnw verify` passe ; l'existant fonctionne ; le schéma cible est validé ; les pages obsolètes ne sont plus accessibles.

### Phase 1 — Cœur communautaire (environ 3 semaines)

**Objectif :** avoir le parcours complet à montrer à l'ODC.

- Inscription par lien (formation + statut), formulaire avec téléphone privé, expiration/quota.
- Demande pour rejoindre une autre formation + validation admin + ajout au groupe.
- Groupes de formation et onglets (Fil, Membres, À propos) ; fil global + fil par groupe ; page **À propos** (description, image de présentation ou vidéo, galerie) ; compteur de **membres** et **en ligne**.
- Publications (titre + texte, image, lien, fichier, vidéo), catégories avec restrictions, commentaires, likes, épinglage.
- Annuaire filtres **Membres / Modérateurs / Administrateurs / En ligne** et **profils publics** (avatar, bio, formations, statut en ligne, date d'inscription, contributions, bouton Chat) ; profil personnel modifiable (avatar, bio).
- Règles, signalements et traitement simple par l'admin.
- Opportunités : filtres, PDF, lien/e-mail, mention « Clôturée » ; notifications d'offres et favoris existants.
- Notifications de base dans la plateforme (cloche, compteur non lu, « tout marquer comme lu ») pour les offres ; les publications/événements viendront en phase 2.

**Critère de sortie :** un nouveau participant peut s'inscrire avec un lien, demander une deuxième formation, publier, commenter, signaler, consulter les opportunités, voir l'annuaire et les profils ; tests unitaires et d'intégration verts.

### Phase 2 — Formation, modération et confiance (environ 2 à 3 semaines)

**Objectif :** compléter la version 1 avec les fonctions de formation, de confort et de modération.

- Classroom : modules et ressources (documents, liens), gestion par admin/modérateur.
- Calendrier : événements présentiel, liens live externes, devoirs/échéances ; vues **mois** et **liste**, bouton « Aujourd'hui » ; modification par l'admin/modérateur ; rappels.
- **Bannière du prochain événement** dans le fil.
- **Sondages** dans les publications (création, vote, résultats).
- **Checklist d'accueil « Welcome! Start here »** configurable par l'admin.
- Rôle modérateur/formateur temporaire, rattaché à un groupe/module ; permissions limitées ; visible dans le filtre **Modérateurs**.
- File de signalements complète (masquer, traiter, rejeter) ; règles éditables.
- Auto-suspension et demande de suppression (avec anonymisation).
- Préférences de notifications ; notifications de publications (résumé) et d'événements ; filtres de la cloche (Tout, Publications, Commentaires/mentions, Opportunités, Événements).
- Tableau de bord admin : vues synthétiques (membres, publications, signalements, opportunités).

**Critère de sortie :** un formateur externe peut se connecter avec un accès limité, déposer les ressources de son module et créer un événement ; un participant voit son agenda et ses ressources ; un signalement est traité.

### Phase 3 — Bêta, notifications avancées et « Bientôt » (environ 2 semaines, après validation)

**Objectif :** finaliser la présentation et préparer la suite.

- Chat interne privé 1 à 1 en bêta (WebSocket, historique, non lus, signalement).
- Bouton WhatsApp privé (lien `wa.me`) marqué « Bientôt » ou activé selon décision.
- Lien de recrutement unique avec validation automatique et ajout automatique au groupe (si priorisé).
- Notifications push navigateur (optionnel) ; import CSV/XLSX avec interface (optionnel).
- Tests de charge k6, test de restauration, vérification de sécurité (401/403, accès croisés, upload).
- Finitions mobile, accessibilité, performances, textes français.

**Critère de sortie :** démonstration complète, rapport de tests de charge, sauvegarde/restauration testées, documentation à jour.

### 8.1 Découpage indicatif des premières tâches (à ajuster par le chef de projet)

| Ordre | Tâche | Dépend de | Priorité |
|---|---|---|---|
| 1 | Migration V3 (groupes, membres, catégories, publications, sondages, checklist, fichiers, ressources, événements, signalements, messages, notifications, profil/présence) — Eldad | Modèle validé | Bloquant |
| 2 | Rôle modérateur + rattachement groupe/module + permissions | Migration | Phase 2 |
| 3 | Liens d'inscription + formulaire public + téléphone privé | Migration + auth | Phase 1 |
| 4 | Demande de rejoindre une formation + validation admin | Groupes | Phase 1 |
| 5 | Groupes + fil global + fil par groupe + page À propos (image/vidéo, galerie) + compteur membres/en ligne | Groupes + publications | Phase 1 |
| 6 | Publications + médias + catégories + commentaires + likes + épinglage | Groupes + stockage fichiers | Phase 1 |
| 7 | Annuaire (filtres Membres/Modérateurs/Administrateurs/En ligne) + profils publics + profil personnel (avatar, bio) | Comptes + présence | Phase 1 |
| 8 | Règles + signalements + modération | Publications | Phase 1–2 |
| 9 | Opportunités : PDF + « Clôturée » + suppression candidature directe + filtres | Offres existantes | Phase 1 |
| 10 | Sondages dans les publications | Publications | Phase 2 |
| 11 | Checklist d'accueil + bannière prochain événement | Groupes + calendrier | Phase 2 |
| 12 | Classroom : modules + ressources | Groupes + fichiers | Phase 2 |
| 13 | Calendrier (vues mois/liste) + agenda + rappels | Groupes + notifications | Phase 2 |
| 14 | Notifications publications/événements + filtres + préférences | Publications + événements | Phase 2 |
| 15 | Auto-suspension / suppression | Comptes | Phase 2 |
| 16 | Chat bêta (liste conversations, non lus, point en ligne) + WhatsApp | Groupes + WebSocket | Phase 3 |
| 17 | Lien de recrutement + import UI + push | Selon arbitrage | Phase 3 |

### 8.2 Risques et parades

| Risque | Conséquence | Parade |
|---|---|---|
| Vouloir tout faire en même temps | Retards, code fragile, démo incomplète | Priorités MoSCoW ; badges « Bientôt » ; phases courtes. |
| Stockage des photos/vidéos sur le serveur | Disque plein, lenteurs, sauvegardes lourdes | Limites de taille, compression, stockage dédié, quotas, sauvegarde externe. |
| E-mails en masse (Gmail 500/j) | Notifications bloquées | Résumés, préférences, fournisseur d'e-mail transactionnel au-delà de la démo. |
| Accès croisés (un participant voit un groupe qui n'est pas le sien) | Fuite de données | Vérification d'appartenance côté serveur à chaque requête + tests dédiés. |
| Téléphone exposé | Perte de confiance | Jamais dans les réponses publiques, chiffrement au stockage, téléphone masqué dans l'admin, aucun log. |
| Chat bêta instable | Mauvaise expérience | Fonctionnalité optionnelle derrière un drapeau, testée à part, fallback message. |
| Dépendance aux autres membres | Blocages | Contrats clairs (`ServiceEmail`, `ServiceJeton`), versions provisoires, fusion régulière dans `develop`. |
| Rupture de service / perte de données | Perte de confiance | Sauvegardes quotidiennes + copie hors serveur, test de restauration, supervision. |

---

## 9. Boîte à outils recommandée

### 9.1 Principe : garder la technologie actuelle

Le projet utilise déjà **Spring Boot (Java)**, **PostgreSQL**, **Flyway**, **Angular** et **Tailwind CSS**. C'est une base solide et moderne, adaptée à la sécurité, à la fiabilité et à une charge de 1 000 utilisateurs simultanés. **On ne change pas de technologie.** On ajoute des briques ciblées seulement là où c'est nécessaire.

### 9.2 Outils par besoin

| Besoin | Outil recommandé | Pourquoi (en simple) | Alternative / vigilance |
|---|---|---|---|
| **Connexion et sécurité** | Spring Security + jeton JWT (déjà prévu) | Standard, éprouvé, intégré au projet ; évite de réinventer l'authentification. | Ne pas stocker les mots de passe autrement que hachés (BCrypt coût 12). |
| **Limiter les abus** (connexion, inscription, signalements, chat) | Bucket4j | Limite le nombre de tentatives par utilisateur ou par adresse, simple et gratuit. | Redis seulement si plusieurs serveurs applicatifs. |
| **Fichiers et médias** (photos, PDF, vidéos) | Stockage de fichiers sur disque protégé ou compatible S3 (MinIO, OVH/Scaleway Object Storage) derrière une interface unique | Les fichiers ne doivent pas être dans la base ; on peut commencer simplement sur disque et passer au stockage cloud sans réécrire le code. | Vérifier la licence si MinIO auto-hébergé ; prévoir sauvegarde et quotas. |
| **Contrôle des fichiers** | Apache Tika + validation des premiers octets + Thumbnailator pour les images | Vérifie le vrai type du fichier (pas seulement l'extension), redimensionne les images et retire les métadonnées. | ClamAV (antivirus) est utile mais consomme 3–4 Go de mémoire ; à activer si le serveur le permet. |
| **Temps réel (chat bêta, notifications)** | Spring WebSocket + STOMP, messages stockés dans PostgreSQL | Déjà dans l'écosystème Spring ; suffisant pour un chat 1 à 1. | Broker externe/Redis seulement si plusieurs instances ; pas de chat de groupe en v1. |
| **Notifications navigateur** | Firebase Cloud Messaging (gratuit) | Standard pour les notifications push sur site web. | Nécessite HTTPS et l'accord de l'utilisateur ; à faire plus tard. |
| **E-mails** | Spring Mail existant (Gmail pour la démo) ; Brevo, MailerSend ou Amazon SES pour la production | Gmail limite à environ 500 destinataires/jour. Un fournisseur transactionnel gère les envois en masse et fournit des statistiques. | Garder l'envoi en arrière-plan + 3 tentatives ; ne jamais envoyer un e-mail par publication sans résumé. |
| **WhatsApp** | Lien officiel `wa.me` (aucune API payante) | Ouvre une conversation sans afficher le numéro dans la plateforme. | L'API WhatsApp Business est payante et inutile ici ; le numéro apparaît dans la conversation WhatsApp elle-même. |
| **Filtres des listes** (opportunités, annuaire, catégories) | Requêtes filtrées PostgreSQL + index | Pas de barre de recherche globale en v1 : les filtres simples suffisent et restent très rapides. | Une recherche plein texte PostgreSQL + `pg_trgm` pourra être ajoutée plus tard si le besoin est confirmé ; pas de moteur externe. |
| **Cache et performance** | Spring Cache + Caffeine (déjà prévu pour les offres) | Évite de recalculer les listes très consultées ; très léger. | Cache court (30–60 s) pour que les nouveautés apparaissent vite. |
| **Statut « en ligne »** | Champ `derniere_activite_le` mis à jour au plus toutes les 2 minutes sur les requêtes authentifiées / WebSocket | Permet un compteur de membres en ligne et un filtre « En ligne » sans temps réel lourd. | Considérer « en ligne » si actif dans les 5 dernières minutes ; ne jamais exposer l'heure exacte de dernière activité aux autres membres. |
| **Traitements en arrière-plan** | Spring `@Async` / `@Scheduled` + éventuellement une table de tâches fiable | E-mails, notifications, nettoyages ne doivent pas bloquer l'utilisateur. | Si plusieurs serveurs : verrouillage (ShedLock) pour éviter les doublons. |
| **Supervision** | Spring Boot Actuator (déjà présent) + Prometheus/Grafana ou Uptime Kuma | Savoir si le service va bien, suivre les erreurs et les temps de réponse. | Commencer simple : santé + alertes disque/erreurs. |
| **Tests de charge** | k6 | Simule 1 000 utilisateurs et vérifie les objectifs de temps de réponse. | À lancer sur un environnement de recette, pas en production. |
| **Sécurité des dépendances** | Dependabot/Renovate + OWASP Dependency-Check + Trivy (images Docker) | Détecte les failles connues dans les bibliothèques et images. | À intégrer à la CI quand Eldad le permet. |
| **Frontend** | Angular 22 + Tailwind (déjà en place), Angular CDK, PWA | Une seule technologie front, site installable sur mobile, rapide sur connexion limitée. | Éviter d'ajouter plusieurs bibliothèques UI lourdes ; rester léger. |

### 9.3 Sécurité : les règles à ne jamais oublier

1. **Vérifier les droits à chaque requête, côté serveur.** Le fait de cacher un bouton dans l'interface ne protège rien. Un participant ne doit pas pouvoir lire le groupe, les ressources ou les messages d'un autre en modifiant l'adresse.
2. **Séparer les rôles** : administrateur, participant, modérateur limité à son groupe/module.
3. **Téléphone privé** : jamais dans l'annuaire, les publications, les messages d'erreur ou les journaux. Stockage chiffré + empreinte pour garantir l'unicité.
4. **Mots de passe** : BCrypt coût 12, jamais en clair ; blocage temporaire après 5 échecs ; jetons d'activation/réinitialisation à usage unique, expirants, stockés uniquement sous forme d'empreinte.
5. **Fichiers** : vérifier le type réel, la taille, le nom aléatoire, stocker hors du dossier public, servir avec les bons en-têtes, limiter les téléchargements aux personnes autorisées. Pour les images : les redimensionner et retirer les métadonnées.
6. **Limiter les abus** : Bucket4j sur la connexion, l'inscription, la réinitialisation, les signalements, le chat et les téléchargements.
7. **Journaliser les actions sensibles** (suspension, suppression, validation de demande, masquage de contenu, modification de rôle) dans un journal d'audit, sans données personnelles inutiles.
8. **Configurer HTTPS, CORS, en-têtes de sécurité** (déjà prévus dans le déploiement).
9. **Appliquer les bonnes pratiques OWASP** (Top 10, contrôle d'accès, upload de fichiers, JWT).
10. **Tester la sécurité** : tests 401/403 et tests d'accès croisés (un participant ne voit pas le groupe d'un autre, un modérateur ne voit pas les téléphones, etc.).

### 9.4 Fiabilité : ce qui doit être solide

- **Sauvegardes quotidiennes** de la base et des fichiers, conservées 7 jours minimum, **copiées hors du serveur**, avec un **test de restauration** documenté (déjà en place, à refaire après l'ajout des médias).
- **Envois d'e-mails en arrière-plan** avec nouvelles tentatives ; jamais bloquants pour l'utilisateur.
- **Notifications fiables** : enregistrer la notification et l'envoyer après validation de l'opération ; éviter les doublons.
- **Surveillance** : santé du service, espace disque, erreurs 500, échecs d'e-mails, temps de réponse. Alerte si le disque dépasse 80 %.
- **Transactions** : une inscription ou une acceptation de demande crée le compte, le parcours et l'appartenance au groupe ensemble ; en cas d'erreur, rien n'est à moitié créé.
- **Fonctionnement dégradé** : si l'envoi d'e-mail échoue, l'action principale reste réussie et l'échec est journalisé.

### 9.5 Gérer un grand nombre d'utilisateurs

Objectif du cahier des charges : **1 000 utilisateurs connectés en même temps** consultent les offres, avec 95 % des réponses en moins de 3 secondes et moins de 1 % d'erreurs.

- **Pagination partout** (20 par défaut, 100 maximum), jamais de liste complète chargée d'un coup.
- **Index de base de données** sur les requêtes fréquentes ; éviter les requêtes dans les boucles.
- **Cache court** pour les listes très consultées (offres, catégories, groupes).
- **Fichiers servis séparément** : Nginx ou stockage objet, pas via l'API Java pour les gros médias.
- **Compression et cache navigateur** pour le site Angular ; images en WebP de tailles adaptées.
- **Montée en charge progressive** : commencer avec un serveur raisonnable (4 processeurs, 8 Go de mémoire, disque SSD), puis ajouter un second serveur applicatif derrière Nginx si nécessaire. Les jetons JWT sont sans état, donc l'ajout d'un serveur est simple.
- **Tests de charge k6** avant la mise en production, plus un test de restauration.

### 9.6 Ce qu'on évite pour cette version

- **Microservices, Kubernetes, Kafka, Elasticsearch** : trop lourds à exploiter pour l'équipe et inutiles pour la charge visée.
- **Keycloak ou un fournisseur d'identité externe** : la sécurité Spring prévue suffit.
- **WhatsApp Business API** : coûteuse et inutile ; un simple bouton `wa.me` suffit pour le besoin.
- **Stockage des photos/vidéos dans la base de données** : mauvais pour les performances et les sauvegardes.
- **ClamAV sur un petit serveur** : à réserver à un serveur avec assez de mémoire ; sinon, utiliser un service de scan ou se limiter aux types autorisés et à un stockage isolé.
- **Un e-mail à chaque publication** : risque de blocage Gmail et de spam ; préférer les résumés et les préférences.
- **Recherche globale (Elasticsearch, Algolia, etc.)** : non demandée pour la v1 ; les filtres PostgreSQL suffisent.

---

## 10. Ce que le chef de projet doit valider

- [ ] Valider le périmètre de la phase 1 (démo) et les fonctions affichées « Bientôt » / « Bêta ».
- [ ] Valider les hypothèses du chapitre 6 (notamment groupe = formation, fil global, lien d'inscription, chat/WhatsApp, suppression, nom affiché, recherche, page À propos, sondages, checklist, statut « en ligne »).
- [ ] Confirmer que la déclaration de formation/attestation, la candidature directe, la gamification, Follow/Followers, le nom d'utilisateur (@handle) et la recherche globale/par groupe sont bien retirés.
- [ ] Confirmer les compléments issus des captures mobiles : sondages, checklist d'accueil, page À propos avec image ou vidéo + galerie, bannière du prochain événement, compteur de membres et « en ligne », filtre Modérateurs distinct des Administrateurs.
- [ ] Confirmer le délai de suppression de compte (30 jours proposé) et la politique de conservation des publications.
- [ ] Valider l'ordre de la feuille de route et la répartition des tâches entre les membres.
- [ ] Demander à Eldad de préparer la migration de base après validation du modèle (annexe technique).

---

## 11. Fichiers du dossier

| Fichier | Rôle |
|---|---|
| `RAPPORT-ODC-CONNECT.md` | Le présent rapport, lisible par le chef de projet et le client. |
| `ANNEXE-TECHNIQUE-POUR-CLAUDE.md` | Précisions techniques pour Claude : modèle de données, endpoints, droits, sécurité, tests, tâches. À lire après validation du rapport. |
| `MATRICE-FONCTIONNALITES.csv` | La liste des fonctionnalités au format tableur (domaine, priorité, phase, badge, effort). |
| `SOURCES.md` | Liens vers les captures Skool et les références techniques utilisées. |
| `captures/` | Captures Skool : 5 pages publiques/aperçus + 13 captures mobiles fournies par le client (`06-mobile-IMG_*.png`). |
| `README.md` | Guide d'utilisation du dossier. |

---

## 12. Journal de consolidation (23 décembre 2026)

Cette section récapitule les apports des échanges et des captures mobiles pour vérifier qu'aucune contradiction ne subsiste.

| Point | Décision finale | Où c'est répercuté |
|---|---|---|
| Nom d'utilisateur | Pas de @handle ni de colonne dédiée ; affichage nom + prénom, homonymes acceptés ; e-mail unique pour la connexion. | Rapport 1.4, 2.2, 3, 4.2, 5.1, 6 ; annexe 3.1, 5.2, 6.7 ; matrice. |
| Recherche | Pas de barre de recherche globale ni par groupe en v1 ; filtres simples uniquement. | Rapport 2.2, 3, 4.2, 4.3, 4.4, 5.2, 5.3, 6, 9.2 ; annexe 1.3, 5, 9 ; matrice. |
| Follow / Followers | Retiré. | Rapport 1.2, 2.2, 3, 4.2, 4.8 ; matrice. |
| Groupes | Un groupe par formation, comme une communauté Skool ; fil global + fil par groupe ; sélecteur de groupes. | Rapport 1.4, 3, 4.3, 5.2 ; annexe ; matrice. |
| Sondages | Oui, dans les publications : 2 à 5 options, un vote par membre, résultats après vote. | Rapport 2.2, 3, 4.3, 5.2, 6 ; annexe 3.2, 5.4, 6.8, 10 ; matrice. |
| Checklist d'accueil | Oui, « Welcome! Start here », tâches simples et progression par participant. | Rapport 2.2, 3, 4.3, 5.2, 6 ; annexe 3.2, 5.5, 6.8, 10 ; matrice. |
| Membres et « en ligne » | Nombre de membres et personnes actives dans les 5 dernières minutes affichés sur le groupe, dans À propos et l'annuaire ; filtre « En ligne ». | Rapport 1.1, 2.2, 3, 4.2, 4.3, 5.5, 6 ; annexe 3.1, 6.7 ; matrice. |
| Page À propos | Description, image de présentation ou vidéo par lien externe, galerie, membres/modérateurs, règles. | Rapport 2.2, 3, 4.3, 5.2, 6 ; annexe 3.2, 5.3, 6.8 ; matrice. |
| Bannière événement | Prochain événement à venir dans le fil (horaire + lien), masquée si aucun. | Rapport 2.2, 3, 4.3, 5.2, 5.4, 6 ; annexe 5.5, 6.8 ; matrice. |
| Annuaire / profils | Filtres Membres / Modérateurs / Administrateurs / En ligne ; fiche membre (avatar, bio, formations, en ligne, date d'inscription, contributions, Chat) ; profil personnel modifiable (avatar, bio). Les modérateurs ne sont pas mélangés aux administrateurs. | Rapport 2.2, 3, 4.2, 5.5, 5.7 ; annexe 3.1, 4, 5.2, 6.1, 6.7 ; matrice. |
| Notifications et chat | Cloche avec « tout marquer comme lu » et filtres simples ; chat interne bêta avec liste, non lus, point en ligne, tout marquer comme lu ; pas de recherche. | Rapport 3, 4.3, 4.6, 5.6 ; annexe 5.6, 6.4, 6.5 ; matrice. |
| Décisions de la session principale | Maintenues : chat interne bêta + WhatsApp plus tard ; retrait déclaration/attestation et candidature directe ; gamification exclue ; partenaires sans compte ; « Clôturée » en français. | Ensemble du rapport et de l'annexe. |
