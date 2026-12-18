# Travailler avec ton agent IA sur ODC CONNECT

Ce dossier contient tout ce qu'il faut pour que ton IA (Claude, Copilot, Cursor, ChatGPT/Codex, Gemini…) fasse ta partie du back-end, en respectant le projet.

| Fichier | Pour qui |
|---|---|
| `AGENTS.md` (racine du dépôt) | Règles du projet, lues par l'agent |
| `CLAUDE.md` (racine du dépôt) | Renvoie vers `AGENTS.md` pour Claude Code |
| `docs/agents/isabelle.md` | Isabelle : sécurité, connexion, activation, mot de passe oublié |
| `docs/agents/jean-jacques.md` | Jean-Jacques : participants, importation, formations suivies |
| `docs/agents/barry.md` | Barry : offres, recherche, performance |
| `docs/agents/pare.md` | Paré : notifications, e-mails, favoris, candidatures, tâches planifiées |

## 1. Préparer ton poste (une seule fois)

Si ce n'est pas déjà fait, suis le guide « ODC Connect : démarrer sur le projet » (installation, `.env`, base Docker).
Ensuite, récupère ces fichiers :

```powershell
git switch ta_branche
git pull origin develop
```

## 2. Choisir comment utiliser ton IA

**Agent dans le terminal ou l'éditeur (le mieux)** : Claude Code, GitHub Copilot (mode agent dans VS Code), Cursor, Codex…
Ouvre le dossier `odc-connect` dans l'outil. Il lit `AGENTS.md` (ou `CLAUDE.md`) tout seul, lit le code, écrit les fichiers et lance les tests.

**IA dans le navigateur (ChatGPT, Claude.ai, Gemini…)** : elle ne voit pas ton projet. Au début de la conversation, colle `AGENTS.md`, ta fiche, et les fichiers du projet qu'elle demande. Tu copies ensuite toi-même les fichiers qu'elle te donne, et tu lances les tests.

## 3. Travailler tâche par tâche

Ta fiche découpe ta partie en tâches numérotées. **Une tâche = une pull request.** Pour chaque tâche :

1. Donne à ton IA le message de départ de ta fiche, en précisant le numéro de la tâche.
2. Laisse-la travailler, puis **lis ce qu'elle a fait**. Demande-lui d'expliquer ce que tu ne comprends pas.
3. Lance les tests (Docker Desktop doit être ouvert) :
   ```powershell
   cd backend
   .\mvnw verify
   ```
   Il faut voir `BUILD SUCCESS`. Sinon, donne l'erreur à ton IA.
4. Envoie ton travail :
   ```powershell
   cd ..
   git add .
   git commit -m "Tâche 2 : ce qui a été fait"
   git push
   ```
5. Sur GitHub, crée la pull request (base : `develop` ← compare : ta branche). Colle l'explication des fichiers donnée par ton IA dans la description.
6. Attends la coche verte « CI backend », puis préviens Eldad.

Après chaque fusion dans `develop`, mets ta branche à jour avant la tâche suivante :

```powershell
git pull origin develop
```

## 4. Règles à rappeler à ton IA si elle les oublie

- Ne jamais modifier les scripts Flyway (`db/migration`), ni en créer : la base est gérée par Eldad.
- Ne toucher qu'aux fichiers de ta partie. Dans `pom.xml`, seulement les dépendances listées dans ta fiche.
- Ne jamais utiliser ni montrer le fichier `.env`.
- Tous les noms et messages en français.

## 5. Important pour la soutenance

Le formateur va te poser des questions sur **ton** code. Pour chaque fichier, tu dois savoir dire à quoi il sert et comment il marche. Avant chaque pull request, demande à ton IA : « Explique-moi simplement chaque fichier que tu as créé ou modifié, comme à un débutant. »
