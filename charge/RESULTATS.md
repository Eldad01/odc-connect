# Résultats du test de charge (issue #34)

À remplir après chaque scénario. Les valeurs se lisent :

- **p95** et **erreurs** : dans le résumé k6 (`http_req_duration` ligne `p(95)`, `http_req_failed`) ou dans le fichier `.json` de `resultats/` ;
- **CPU max** et **mémoire max** : dans le fichier `surveillance-*.csv` du scénario (colonnes `cpu_pourcent` et `memoire_utilisee`). Le CPU est en pourcentage d'un cœur : 125 % = la totalité des 1,25 vCPU de l'API.

## Conditions du test

| Élément | Valeur |
|---|---|
| Date | |
| PC serveur (processeur, mémoire) | |
| Limites de la pile | API 1,25 vCPU / 2,5 Go · PostgreSQL 0,6 vCPU / 1,2 Go · nginx 0,15 vCPU / 0,3 Go |
| Réseau | Wi-Fi (direct) ; « 3G » simulée : 200 ms ± 50 ms par sens, 125 Ko/s par connexion |
| Données | 50 000 participants, 200 formations, 2 000 offres, 500 000 messages |
| Version testée (commit) | |

## Exigences du cahier des charges

| Exigence | Seuil |
|---|---|
| Réponses (toutes) | 95 % en moins de 3 s |
| Liste des offres | p95 < 3 s |
| Filtre et recherche | p95 < 2 s |
| Erreurs | moins de 1 % |

## Tableau des résultats

| # | Scénario | Utilisateurs | Réseau | p95 global | p95 liste | p95 filtre | p95 recherche | Erreurs | CPU max API | CPU max PostgreSQL | Mémoire max API | Mémoire max PostgreSQL | Verdict |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 1 | offres (essai) | 20 | direct | | | | | | | | | | |
| 2 | connexion | 1 → 20 /s | direct | | — | — | — | | | | | | |
| 3 | offres | 1 000 | direct | | | | | | | | | | |
| 4 | offres | 1 000 | 3g | | | | | | | | | | |
| 5 | messagerie | 1 000 | direct | | — | — | — | | | | | | |
| 6 | mixte | 1 000 | direct | | | | | | | | | | |
| 7 | mixte | 1 000 | 3g | | | | | | | | | | |
| 8 | messagerie-pire-cas | 1 000 | direct | | — | — | — | | | | | | |
| 9 | rupture | jusqu'à 3 000 | direct | | | | | | | | | | |

Verdict : **Conforme** (tous les seuils respectés), **Non conforme** (préciser le seuil dépassé) ou **Non applicable**.

## Détail du scénario « connexion » (coût de BCrypt)

| Palier | p95 connexion | Erreurs | Itérations perdues (`dropped_iterations`) | CPU max API |
|---|---|---|---|---|
| 1 /s | | | | |
| 5 /s | | | | |
| 10 /s | | | | |
| 20 /s | | | | |

Débit maximal de connexions tenu avec p95 < 3 s : …… connexions par seconde.

## Détail du scénario « rupture »

| Palier | p95 global | Erreurs | CPU max API | CPU max PostgreSQL | Observation |
|---|---|---|---|---|---|
| 1 000 | | | | | |
| 1 500 | | | | | |
| 2 000 | | | | | |
| 3 000 | | | | | |

Nombre d'utilisateurs simultanés au moment de l'arrêt (ou « aucun arrêt ») : ……

## Conclusion

- Exigence « 1 000 utilisateurs, p95 < 3 s, < 1 % d'erreurs » : **……**
- Goulot d'étranglement observé (API, PostgreSQL, réseau, BCrypt…) : ……
- Recommandations : ……
