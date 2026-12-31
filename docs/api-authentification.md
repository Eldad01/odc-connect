# API de connexion (« Se souvenir de moi »)

Ce document décrit la connexion, le renouvellement de la session et la déconnexion, avec l'option
« Se souvenir de moi » ajoutée au lot 14. Les adresses sont sous `/api` en production (nginx).

## Deux jetons

- **Jeton d'accès** (JWT, 15 minutes) : renvoyé dans le corps de la réponse. Le frontend l'envoie dans
  l'en-tête `Authorization: Bearer …`.
- **Jeton de renouvellement** : dans le cookie `jeton_renouvellement` (HttpOnly, Secure, SameSite=Strict,
  chemin `/`). Le JavaScript ne peut pas le lire ; le navigateur l'envoie tout seul à `POST /auth/renouvellement`.
  Il est à usage unique : chaque renouvellement le remplace.

## POST /auth/connexion (public)

```json
{ "email": "awa@exemple.com", "motDePasse": "MotDePasse2026", "seSouvenirDeMoi": false }
```

`seSouvenirDeMoi` est facultatif :

| Valeur | Session | Cookie |
|---|---|---|
| absent ou `true` | 7 jours, prolongée de 7 jours à chaque renouvellement (comportement d'avant le lot 14) | `Max-Age=604800` (7 jours) |
| `false` | 12 heures au plus depuis la connexion, jamais prolongée | cookie de session, sans `Max-Age` : effacé à la fermeture du navigateur |

Réponse **200** :

```json
{
  "jetonAcces": "eyJhbGciOi…",
  "typeJeton": "Bearer",
  "expireDans": 900,
  "role": "PARTICIPANT",
  "prenom": "Awa",
  "nom": "Kaboré"
}
```

Erreurs (inchangées) : **401** adresse ou mot de passe incorrect (même message dans les deux cas) ; **403** compte
pas encore actif ou suspendu ; **423** compte bloqué 15 minutes après 5 échecs en 15 minutes ; **503** avec
`Retry-After: 5` si trop de connexions arrivent en même temps.

## POST /auth/renouvellement (public, avec le cookie)

Sans corps. Renvoie un nouveau jeton d'accès (même réponse que la connexion) et un nouveau cookie.

- Session de 7 jours : nouveau jeton de 7 jours, cookie de 7 jours.
- Session courte : le nouveau jeton garde **exactement la date de fin d'origine** (12 heures après la connexion)
  et le cookie reste un cookie de session. Une session courte ne devient jamais une session de 7 jours.
- Après la fin de la session, ou avec un jeton déjà utilisé : **401** « Votre session a expiré : reconnectez-vous. »

## POST /auth/deconnexion (connecté)

Invalide tous les jetons de renouvellement du compte (sessions courtes comprises) et efface le cookie (**204**).

## Inscription par un lien d'invitation

La connexion automatique après `POST /invitations/inscription` ouvre une session courte, comme
`seSouvenirDeMoi: false` (voir `docs/api-invitations.md`).

## Comment c'est fait (pour les développeurs)

- Les jetons des sessions courtes sont dans la même table `jeton`, avec le même type `RAFRAICHISSEMENT` : ils sont
  consommés, invalidés à la déconnexion et effacés comme les autres. Aucune migration n'a été nécessaire.
- Leur valeur commence par `s.` ; seule l'empreinte SHA-256 de la valeur complète est enregistrée. Retirer ou
  ajouter le préfixe donne un jeton inconnu : on ne peut pas transformer une session courte en session longue.
- Au renouvellement, la date de fin du jeton consommé est reprise pour le nouveau jeton (`JetonsSessionCourte`).
  Le contrat partagé `ServiceJeton` n'a pas changé.
