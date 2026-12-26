// Recherche du point de rupture : le scénario mixte par paliers de 1 000, 1 500, 2 000 puis
// 3 000 utilisateurs (montée de 5 min puis maintien de 5 min à chaque palier).
// Le test s'arrête de lui-même si plus de 5 % des consultations échouent.
//
//   k6 run -e BASE_URL=https://IP_DU_SERVEUR:8443 rupture.js
//
// Le palier atteint au moment de l'arrêt se lit dans le résumé (métrique vus_max) et dans le
// fichier de surveillance (CPU et mémoire).
import { optionsCommunes, seuilsConnexion, preparer } from './commun.js';
import { visiteMixte } from './mixte.js';

export const options = {
    ...optionsCommunes,
    scenarios: {
        rupture: {
            executor: 'ramping-vus',
            startVUs: 0,
            stages: [
                { duration: '5m', target: 1000 }, { duration: '5m', target: 1000 },
                { duration: '5m', target: 1500 }, { duration: '5m', target: 1500 },
                { duration: '5m', target: 2000 }, { duration: '5m', target: 2000 },
                { duration: '5m', target: 3000 }, { duration: '5m', target: 3000 },
                { duration: '2m', target: 0 },
            ],
            gracefulRampDown: '30s',
        },
    },
    thresholds: {
        // Arrêt automatique au-delà de 5 % d'erreurs sur les consultations (évalué après 1 minute).
        'http_req_failed{type:consultation}': [{ threshold: 'rate<0.05', abortOnFail: true, delayAbortEval: '1m' }],
        'http_req_duration{type:consultation}': ['p(95)<3000'],
        'http_req_duration{type:consultation,action:filtre}': ['p(95)<2000'],
        'http_req_duration{type:consultation,action:recherche}': ['p(95)<2000'],
        ...seuilsConnexion,
    },
};

export function setup() {
    return preparer();
}

export default function (donnees) {
    visiteMixte(donnees);
}
