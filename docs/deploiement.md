# Installer ODC CONNECT sur un serveur (recette ou production)

Exigences : cahier des charges, sections 4.2 (HTTPS) et 4.3 (environnements, sauvegarde).
La recette et la production s'installent de la même façon, sur deux serveurs différents, chacun avec son propre `.env.prod`.

## 1. Ce qu'il faut avant de commencer (à fournir par l'ODC, point P 5)

- Un serveur Linux (par exemple Ubuntu 24.04) avec au moins 2 processeurs et 4 Go de mémoire.
- Un nom de domaine (par exemple `odcconnect.bf`) qui pointe vers l'adresse IP du serveur.
- L'adresse Gmail d'envoi et son mot de passe d'application.

## 2. Préparer le serveur

    sudo apt update && sudo apt install -y git certbot
    curl -fsSL https://get.docker.com | sudo sh
    sudo git clone https://github.com/Eldad01/odc-connect.git /opt/odc-connect
    cd /opt/odc-connect

## 3. Les réglages

    cp deploiement/.env.prod.exemple deploiement/.env.prod
    nano deploiement/.env.prod

Remplacer chaque valeur : mot de passe de la base (long et unique), adresse du site (`https://` + le domaine),
adresse Gmail et son mot de passe d'application. En recette, mettre les deux lignes `SPRINGDOC_..._ENABLED` à `true`.

### E-mails : l'API refuse de démarrer si Gmail manque

`deploiement/compose.prod.yaml` donne `APP_PRODUCTION=true` à l'API (rien à mettre dans `.env.prod`). En production,
l'API **refuse de démarrer**, avec un message clair dans `sudo docker compose -f deploiement/compose.prod.yaml logs backend` :

- si `MAIL_USERNAME` ou `MAIL_PASSWORD` est vide dans `.env.prod` : sans e-mail, personne ne pourrait activer son
  compte ni réinitialiser son mot de passe ;
- si `EMAIL_AFFICHER_LIENS` vaut `true` : les liens d'activation et de réinitialisation, avec leur jeton, seraient
  écrits dans les journaux. Cette variable ne sert qu'en développement ; ne jamais la mettre dans `.env.prod`.

Corriger `.env.prod`, puis relancer avec `sudo docker compose -f deploiement/compose.prod.yaml up -d`.
Détails : `docs/emails.md`.

### Premier administrateur

Au premier démarrage, s'il n'existe encore aucun administrateur, l'API en crée un à partir de
`ADMIN_EMAIL`, `ADMIN_PRENOM`, `ADMIN_NOM` et `ADMIN_MOT_DE_PASSE` (8 caractères au moins).
Le compte est actif tout de suite ; son mot de passe est haché avec BCrypt et n'apparaît jamais dans les journaux.

- Si un administrateur existe déjà, ces variables sont ignorées.
- Si elles sont vides, l'API démarre quand même et écrit un avertissement dans les journaux :
  les remplir puis relancer avec `sudo docker compose -f deploiement/compose.prod.yaml up -d`.
- Après la première connexion, changer ce mot de passe avec « Mot de passe oublié »,
  puis vider `ADMIN_MOT_DE_PASSE` dans `.env.prod`.

### Adresse des visiteurs (réseau Docker)

Les trois conteneurs (nginx, API, base) sont sur le réseau `odc-reseau`, dont le sous-réseau est fixé à
`172.28.0.0/24` dans `deploiement/compose.prod.yaml`. L'API reçoit `PROXYS_DE_CONFIANCE=172.28.0.0/24` dans ce même
fichier (rien à mettre dans `.env.prod`).

Pourquoi : pour limiter les abus sur les liens d'invitation (20 requêtes par minute et par adresse IP), l'API doit
connaître l'adresse du visiteur. nginx la lui transmet dans l'en-tête `X-Real-IP`. L'API ne croit cet en-tête que
s'il vient d'une adresse de ce sous-réseau, c'est-à-dire de nginx ; un visiteur qui l'inventerait est ignoré.

- Si `172.28.0.0/24` est déjà pris sur le serveur (`docker network ls`, puis `docker network inspect`), choisir un
  autre sous-réseau privé et le changer **aux deux endroits** du fichier : `networks` en bas, et
  `PROXYS_DE_CONFIANCE` du service `backend`.
- Si les deux valeurs ne correspondent pas, l'API compte tous les visiteurs comme une seule adresse (celle de nginx) :
  au-delà de 20 inscriptions par minute pour tout le site, elle répondrait 429.
- Vérifier après le lancement : `sudo docker network inspect odc-connect-prod_odc-reseau` doit montrer le sous-réseau
  `172.28.0.0/24`.

### Documentation Swagger coupée en production

`deploiement/compose.prod.yaml` donne `SPRINGDOC_API_DOCS_ENABLED=false` et `SPRINGDOC_SWAGGER_UI_ENABLED=false` à
l'API : en production, `/api/v3/api-docs` et `/api/swagger-ui.html` répondent 404, pour ne pas publier la liste de
toutes les routes. Rien ne change en développement : Swagger reste sur `http://localhost:8080/swagger-ui.html`.
Vérifier après le lancement : `curl -k -o /dev/null -w "%{http_code}" https://<domaine>/api/v3/api-docs` doit
afficher `404`.

## 4. Le certificat HTTPS (Let's Encrypt, gratuit)

Le port 80 doit être libre (Nginx pas encore lancé) :

    sudo certbot certonly --standalone -d odcconnect.bf
    sudo mkdir -p deploiement/certificats
    sudo cp /etc/letsencrypt/live/odcconnect.bf/fullchain.pem deploiement/certificats/certificat.pem
    sudo cp /etc/letsencrypt/live/odcconnect.bf/privkey.pem deploiement/certificats/cle.pem

Le certificat est valable 90 jours. Pour le renouveler automatiquement, ajouter avec `sudo crontab -e` :

    0 4 * * 1 certbot renew --quiet --pre-hook "docker stop odc-prod-nginx" --post-hook "cp /etc/letsencrypt/live/odcconnect.bf/fullchain.pem /opt/odc-connect/deploiement/certificats/certificat.pem && cp /etc/letsencrypt/live/odcconnect.bf/privkey.pem /opt/odc-connect/deploiement/certificats/cle.pem && docker start odc-prod-nginx"

## 5. L'application Angular

Copier le contenu du dossier compilé d'Angular (`ng build`, dossier `dist/.../browser`) dans `deploiement/site/`.

## 6. Lancer

    sudo docker compose -f deploiement/compose.prod.yaml up -d --build
    sudo docker compose -f deploiement/compose.prod.yaml ps

Vérifier : `https://odcconnect.bf` (le site), `https://odcconnect.bf/api/actuator/health` (`"status":"UP"`).

## 7. La sauvegarde quotidienne

Avec `sudo crontab -e` (voir aussi `docs/sauvegarde.md`) :

    0 2 * * * cd /opt/odc-connect && CONTENEUR_DB=odc-prod-db bash scripts/sauvegarde.sh >> /var/log/odc-sauvegarde.log 2>&1

## 8. Mettre à jour l'application

    cd /opt/odc-connect
    sudo git pull origin main
    sudo docker compose -f deploiement/compose.prod.yaml up -d --build

Les nouvelles migrations Flyway s'appliquent toutes seules au démarrage de l'API.
Ne jamais utiliser `docker compose down -v` : l'option `-v` efface la base.
