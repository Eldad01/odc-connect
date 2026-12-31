# Test de charge ODC CONNECT (issue #34)

Ce dossier contient tout ce qu'il faut pour vérifier l'exigence du cahier des charges :

> 1 000 utilisateurs connectés en même temps qui consultent les offres : 95 % des réponses en
> moins de 3 secondes et moins de 1 % d'erreurs. Liste des offres < 3 s ; filtre et recherche < 2 s.

Deux ordinateurs sur le même Wi-Fi :

- **le serveur** (PC d'Eldad, Windows + Docker Desktop) fait tourner la pile de production, bridée
  comme un petit serveur : **2 vCPU et 4 Go au total** (API 1,25 vCPU / 2,4 Go, PostgreSQL 0,6 vCPU /
  1,2 Go, nginx 0,15 vCPU / 0,4 Go) ;
- **le client** (2e PC) lance k6, qui simule les utilisateurs.

Entre les deux, Toxiproxy offre deux entrées :

| Port | Nom | Réseau simulé |
|---|---|---|
| 8443 | direct | le Wi-Fi tel quel |
| 9443 | 3g | 200 ms ± 50 ms de latence dans chaque sens, environ 125 Ko/s par connexion |

La base de test s'appelle `odc_charge`. Elle vit dans un volume Docker à part
(`odc-connect-charge_odc-charge-db-data`) : la base de développement (`odc-db`) et celle de
production ne sont jamais touchées.

## Contenu du dossier

| Fichier | Rôle |
|---|---|
| `compose.charge.yaml` | La pile de production bridée (PostgreSQL, API lancée depuis le jar, nginx en HTTPS, Toxiproxy). |
| `.env.charge.exemple` | Modèle des variables de la pile. Le vrai `.env.charge` n'est jamais envoyé sur GitHub. |
| `generer-certificat.ps1` | Crée un certificat HTTPS auto-signé dans `certificats/` (ignoré par Git). |
| `configurer-toxiproxy.ps1` | Crée les entrées « direct » et « 3g » de Toxiproxy. |
| `donnees/remplir.sql` | Remplit `odc_charge` : 50 000 participants, 2 000 offres, 500 000 messages… |
| `surveillance.ps1` | Relève le CPU et la mémoire des conteneurs toutes les 5 s dans un fichier CSV. |
| `k6/` | Les scénarios k6, le lanceur `lancer.ps1`, les fonctions communes (`commun.js`) et le comportement du frontend pour la messagerie (`frontend.js`). |
| `resultats/` | Les résumés k6 et les relevés de surveillance (ignoré par Git). |
| `RESULTATS.md` | Le tableau à remplir avec les résultats. |

Comptes de test créés par `remplir.sql` (tous actifs, même mot de passe **`ChargeOdc2026!`**) :
`participant1@charge.odc` à `participant50000@charge.odc`, et `admin1@charge.odc` à `admin5@charge.odc`.

---

## Partie 1 : sur le PC d'Eldad (le serveur)

Toutes les commandes se lancent dans **PowerShell**, à la racine du dépôt (le dossier `odc-connect`).
Si PowerShell refuse de lancer un script, taper d'abord :
`Set-ExecutionPolicy -Scope Process -ExecutionPolicy Bypass`.

### 1. Vérifier Docker Desktop

- Docker Desktop doit être lancé.
- Dans Docker Desktop, menu *Settings > Resources* : la machine Docker doit avoir au moins 6 Go de
  mémoire et 4 processeurs (la pile en utilise 4 Go et 2 vCPU au maximum, le reste sert à Docker).
- Brancher le PC sur secteur et empêcher la mise en veille pendant les tests.
- Fermer les applications lourdes (navigateur avec beaucoup d'onglets, IntelliJ…) : elles
  prennent du CPU au serveur et faussent les mesures.

### 2. Préparer le fichier `.env.charge`

```powershell
Copy-Item charge\.env.charge.exemple charge\.env.charge
notepad charge\.env.charge
```

Remplacer `POSTGRES_PASSWORD` et `JWT_SECRET` par de longues valeurs au hasard (au moins
32 caractères pour `JWT_SECRET`). Ce fichier ne sert qu'au test et ne doit pas être envoyé.

### 3. Créer le certificat HTTPS de test

```powershell
.\charge\generer-certificat.ps1
```

Il crée `charge\certificats\certificat.pem` et `cle.pem`. Le navigateur affichera un avertissement
(certificat auto-signé) : c'est normal, k6 est réglé pour l'accepter.

### 4. Démarrer la pile

```powershell
docker compose -f charge\compose.charge.yaml up -d --build
```

La première fois, la construction de l'API prend quelques minutes.

### 5. Attendre que l'API soit prête (Flyway crée les tables)

```powershell
docker logs -f odc-charge-backend
```

Attendre la ligne **`Started BackendApplication`**, puis faire `Ctrl+C` (cela arrête seulement
l'affichage, pas l'API). L'avertissement « Aucun administrateur n'existe » est normal : les
administrateurs de test sont créés à l'étape suivante.

Vérifier ensuite que l'API répond `"status":"UP"` :

```powershell
docker exec odc-charge-nginx wget -qO- http://backend:8080/actuator/health
```

### 6. Remplir la base `odc_charge`

```powershell
docker exec odc-charge-db sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -f /donnees/remplir.sql'
```

Durée : environ 1 minute. À la fin s'affiche le nombre de lignes par table (50 005 utilisateurs,
2 000 offres, 500 000 messages…). Le script refuse de tourner sur une autre base que `odc_charge`,
avant la création des tables, ou sur une base déjà remplie.

### 7. Configurer Toxiproxy

```powershell
.\charge\configurer-toxiproxy.ps1
```

**À refaire après chaque redémarrage du conteneur `odc-charge-toxiproxy`** (ou du PC).

Vérifier depuis le serveur que les deux entrées répondent (le code attendu est 200) :

```powershell
curl.exe -k -s -o NUL -w "%{http_code}`n" -H "Content-Type: application/json" -d '{\"email\":\"participant1@charge.odc\",\"motDePasse\":\"ChargeOdc2026!\"}' https://localhost:8443/api/auth/connexion
curl.exe -k -s -o NUL -w "%{http_code}`n" -H "Content-Type: application/json" -d '{\"email\":\"participant1@charge.odc\",\"motDePasse\":\"ChargeOdc2026!\"}' https://localhost:9443/api/auth/connexion
```

### 8. Ouvrir les ports dans le pare-feu Windows (réseau privé seulement)

1. Vérifier que le Wi-Fi est déclaré comme réseau **privé** :
   `Get-NetConnectionProfile` doit afficher `NetworkCategory : Private`. Sinon : *Paramètres >
   Réseau et Internet > Wi-Fi > (le réseau) > Type de profil réseau : Privé*. Ne pas faire le
   test sur un Wi-Fi public.
2. Ouvrir PowerShell **en tant qu'administrateur** et taper :

```powershell
New-NetFirewallRule -DisplayName "ODC CONNECT test de charge" -Direction Inbound -Protocol TCP -LocalPort 8443,9443 -Profile Private -Action Allow
```

Le port d'administration de Toxiproxy (8474) reste fermé : il n'écoute que sur le PC lui-même.

3. Noter l'adresse IP du PC : `ipconfig`, ligne « Adresse IPv4 » de la carte Wi-Fi
   (par exemple `192.168.1.20`). Il faut la donner au 2e PC.

### 9. Lancer la surveillance pendant chaque test

Dans une **deuxième fenêtre** PowerShell, juste avant de lancer un scénario sur le 2e PC :

```powershell
.\charge\surveillance.ps1
```

Elle écrit un fichier `charge\resultats\surveillance-<date>.csv` (CPU et mémoire de chaque
conteneur toutes les 5 s). Faire `Ctrl+C` quand le scénario est terminé. Un fichier par scénario.

---

## Partie 2 : sur le 2e PC (le client k6)

### 1. Installer k6

Dans PowerShell :

```powershell
winget install k6 --source winget
```

Fermer puis rouvrir PowerShell, et vérifier : `k6 version`.

### 2. Récupérer les scripts

Copier le dossier `charge\k6` du dépôt sur le 2e PC (clé USB, ou `git clone` du dépôt puis
`git checkout eldad`). Ouvrir PowerShell dans ce dossier `k6` :

```powershell
cd C:\chemin\vers\k6
Set-ExecutionPolicy -Scope Process -ExecutionPolicy Bypass
```

### 3. Vérifier la liaison avec le serveur

Remplacer `192.168.1.20` par l'adresse IP du PC d'Eldad :

```powershell
.\lancer.ps1 -Scenario offres -Serveur 192.168.1.20 -Essai
```

`-Essai` lance seulement 20 utilisateurs pendant 1 minute. Toutes les lignes `checks` doivent être
cochées (✓). Si la connexion échoue : vérifier l'adresse IP, le pare-feu (Partie 1, étape 8) et
que les deux PC sont sur le même Wi-Fi.

### 4. Lancer les scénarios

Chaque commande enregistre son résumé dans le dossier `resultats` à côté du dossier `k6`
(par exemple `resultats\offres-direct-20261226-101500.json`).

```powershell
.\lancer.ps1 -Scenario offres     -Serveur 192.168.1.20 -Reseau direct
.\lancer.ps1 -Scenario offres     -Serveur 192.168.1.20 -Reseau 3g
```

| Scénario | Ce qu'il simule | Durée |
|---|---|---|
| `offres` | **Le critère du cahier des charges** : montée à 1 000 participants en 10 min, maintien 10 min, descente. Liste, filtre par formation, recherche par mot-clé, « mes formations », détail. | 22 min |
| `connexion` | 1, 5, 10 puis 20 connexions par seconde (2 min chacune), chacune avec un compte différent : mesure le coût de BCrypt. | 8 min |
| `messagerie` | 1 000 utilisateurs sur la messagerie (montée en 10 min), **comme le vrai frontend** : `/messagerie/etat` toutes les 30 s avec `If-None-Match`, environ 30 % avec une conversation ouverte (nouveaux messages toutes les 5 s avec `If-None-Match`), environ 30 % avec l'onglet caché (aucune requête), 5 % écrivent. | 22 min |
| `messagerie-pire-cas` | L'ancien scénario `messagerie` : les 1 000 utilisateurs ont **tous** une conversation ouverte et l'onglet visible, nouveaux messages toutes les 5 s et liste des conversations toutes les 30 s, sans `If-None-Match`. Sert de comparaison. | 22 min |
| `mixte` | Usage réaliste de tout (montée à 1 000 en 10 min) : offres, messagerie (même comportement du frontend que `messagerie`), annuaire, notifications, carte toutes les 60 s. | 22 min |
| `rupture` | Le scénario mixte à 1 000, 1 500, 2 000 puis 3 000 utilisateurs (montée de 5 min et maintien de 5 min par palier) ; s'arrête seul au-delà de 5 % d'erreurs sur les consultations. | 42 min au plus |

À la fin, k6 affiche un tableau. Une ligne précédée de ✗ dans `THRESHOLDS` veut dire qu'un seuil du
cahier des charges n'est pas respecté (le lanceur l'écrit aussi en clair).

**Connexions et consultations.** Quand trop de connexions arrivent en même temps, l'API répond
503 avec l'en-tête `Retry-After: 5` pour protéger le serveur : les scripts réessaient alors la
connexion après ce délai (plus 0 à 2 s au hasard, 6 essais au plus), comme le fera le frontend, si
bien qu'un 503 suivi d'une réussite n'est pas une erreur. Le cahier des charges porte sur
1 000 utilisateurs **déjà connectés** qui consultent les offres : ses seuils (p95 < 3 s, filtre et
recherche < 2 s, moins de 1 % d'erreurs) sont donc jugés sur les seules requêtes de type
`consultation`, et la connexion est mesurée à part.

Dans le résumé, chaque requête porte un tag `type` : `connexion` (`/auth/*`) ou `consultation`
(tout le reste). Mesures propres à la connexion :

- `connexions_reportees` : nombre d'attentes après un 503 (information) ;
- `connexions_echouees` : connexions définitivement ratées après 6 essais (seuil : moins de 1 %) ;
- `http_req_duration{type:connexion}` : durée des connexions, seuil p95 < 3 s **pour information
  seulement** (un ✗ sur cette ligne n'invalide pas le critère du cahier des charges).

Le scénario `connexion` ne réessaie pas : il mesure la capacité brute de connexions par seconde.

**Messagerie : interroger moins, et sans la base.** Le frontend interroge `/messagerie/etat`
toutes les 30 s et les nouveaux messages toutes les 5 s **seulement dans la conversation
ouverte**, en renvoyant le dernier `ETag` reçu dans `If-None-Match` ; il n'interroge plus rien
quand l'onglet est caché (voir `docs/api-messagerie.md`). Quand rien n'a changé, l'API répond
**304** sans aucune requête à la base : un 304 est une réussite. La mesure `reponses_304` compte
ces réponses (par action : `etat`, `nouveaux-messages`). Les scénarios `messagerie` et `mixte`
suivent ce comportement ; `messagerie-pire-cas` garde l'ancien, pour comparer.

Les adresses qui contiennent un identifiant sont regroupées sous un même nom dans le résumé (par
exemple `/offres/{id}` ou `/messagerie/conversations/{id}/messages?apres`), et l'étiquette `url`
n'est plus enregistrée : k6 n'affiche plus l'avertissement sur le trop grand nombre de séries
(« unique time series »).

### Ordre conseillé

Laisser **2 minutes de calme** entre deux scénarios (le CPU du serveur doit redescendre), et
relancer la surveillance (Partie 1, étape 9) avant chacun.

1. `offres -Essai` en direct (vérifier que tout marche).
2. `connexion` en direct.
3. `offres` en direct → **résultat principal pour le cahier des charges**.
4. `offres` en 3g.
5. `messagerie` en direct.
6. `mixte` en direct.
7. `mixte` en 3g.
8. `messagerie-pire-cas` en direct (comparaison avec l'ancien comportement, facultatif).
9. `rupture` en direct, en dernier (il pousse le serveur jusqu'à la panne).

Si un scénario échoue très tôt (beaucoup d'erreurs), inutile d'attendre la fin : `Ctrl+C`, puis
noter ce qui s'est passé.

### Que faut-il renvoyer ensuite ?

- Tous les fichiers `.json` du dossier `resultats` du 2e PC (résumés k6).
- Tous les fichiers `surveillance-*.csv` du dossier `charge\resultats` du PC d'Eldad.
- Le tableau `RESULTATS.md` rempli (ou au moins l'heure de début de chaque scénario, pour faire
  correspondre résumés et relevés).
- En cas d'erreurs : `docker logs odc-charge-backend --since 30m > charge\resultats\api.log`.

---

## Partie 3 : tout arrêter et supprimer la base de test

Sur le PC d'Eldad :

```powershell
# Arrête les conteneurs ET supprime les volumes (base odc_charge et attestations de test)
docker compose -f charge\compose.charge.yaml down -v

# Ferme le port du pare-feu (PowerShell administrateur)
Remove-NetFirewallRule -DisplayName "ODC CONNECT test de charge"

# Facultatif : supprime le certificat et le fichier de variables de test
Remove-Item -Recurse charge\certificats, charge\.env.charge
```

`down -v` ne supprime que les volumes du projet `odc-connect-charge` : les bases de développement
et de production ne sont pas concernées. Pour retrouver une base de test neuve, refaire la
Partie 1 à partir de l'étape 4.

## Bon à savoir

- La pile utilise les mêmes images que la production (`postgres:18`, `nginx:stable-alpine`, l'API
  construite par `backend/Dockerfile` et lancée avec `java -jar`), le même `deploiement/nginx.conf`
  (HTTPS, HTTP/2, gzip) et la même taille de pool de connexions (`DB_POOL_MAX=20`).
- Seule différence voulue : la vérification du serveur d'e-mails est désactivée dans
  `/actuator/health`, car aucun e-mail n'est envoyé pendant le test (les e-mails sont écrits dans
  les journaux de l'API à la place).
- Les comptes, offres et messages de test sont fictifs ; le mot de passe commun n'est utilisé que
  dans la base `odc_charge`.
- Le jeton d'accès dure 15 minutes : chaque utilisateur virtuel le renouvelle avec le cookie,
  comme le frontend, 2 minutes avant son expiration.
- **Lot 13 : conversations de groupe désactivées.** La pile ne donne pas `MESSAGERIE_GROUPES_ACTIVES` :
  l'API garde la valeur par défaut (groupes désactivés), comme en production. `remplir.sql` crée
  toujours les 200 groupes et une partie des messages dans ces groupes : ils restent en base, mais
  la messagerie ne les montre plus. Les scénarios `messagerie.js`, `mixte.js`, `messagerie-pire-cas.js`
  et `rupture.js` marchent sans changement : ils choisissent la conversation à ouvrir dans
  `GET /messagerie/conversations`, qui ne contient plus que des conversations privées (un utilisateur
  sans conversation privée ne fait rien dans la messagerie). **Les résultats de la messagerie ne sont
  donc pas tout à fait comparables à ceux d'avant le lot 13** : moins de conversations par
  utilisateur, plus de messages de groupe à lire, donc une charge un peu plus faible. Le noter dans
  `RESULTATS.md` à côté de chaque mesure faite après le lot 13. Les e-mails « nouvelle offre » et
  « rappel d'offre » sont aussi désactivés par défaut (sans effet sur les mesures : aucun e-mail
  n'est envoyé pendant le test).
