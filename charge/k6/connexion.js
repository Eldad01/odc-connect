// Coût des connexions (BCrypt, coût 12) : débit croissant de 1, 5, 10 puis 20 connexions
// par seconde, 2 minutes par palier. Chaque connexion utilise un compte différent.
//
//   k6 run -e BASE_URL=https://IP_DU_SERVEUR:8443 connexion.js
//
// Lire les résultats palier par palier : http_req_duration{palier:...}. Si le serveur ne suit
// plus, k6 signale des « dropped_iterations » : c'est le débit maximal de connexions.
import http from 'k6/http';
import { check } from 'k6';
import exec from 'k6/execution';
import { API, optionsCommunes, emailParticipant, NOMBRE_PARTICIPANTS } from './commun.js';

const MOT_DE_PASSE = __ENV.MOT_DE_PASSE || 'ChargeOdc2026!';
const DECALAGE = parseInt(__ENV.DECALAGE || '0', 10);

// Paliers : [débit par seconde, nom]
const PALIERS = [[1, '1-par-s'], [5, '5-par-s'], [10, '10-par-s'], [20, '20-par-s']];
const DUREE_PALIER_S = 120;

export const options = {
    ...optionsCommunes,
    scenarios: {
        connexions: {
            executor: 'ramping-arrival-rate',
            startRate: 1,
            timeUnit: '1s',
            preAllocatedVUs: 50,
            maxVUs: 400,
            stages: PALIERS.flatMap(([debit]) => [
                { duration: '10s', target: debit },
                { duration: `${DUREE_PALIER_S - 10}s`, target: debit },
            ]),
        },
    },
    thresholds: {
        http_req_failed: ['rate<0.01'],
        http_req_duration: ['p(95)<3000'],
        'http_req_duration{palier:1-par-s}': ['p(95)<3000'],
        'http_req_duration{palier:5-par-s}': ['p(95)<3000'],
        'http_req_duration{palier:10-par-s}': ['p(95)<3000'],
        'http_req_duration{palier:20-par-s}': ['p(95)<3000'],
    },
};

function palierEnCours() {
    const ecoule = (Date.now() - exec.scenario.startTime) / 1000;
    const index = Math.min(PALIERS.length - 1, Math.floor(ecoule / DUREE_PALIER_S));
    return PALIERS[index][1];
}

export default function () {
    const numero = ((exec.scenario.iterationInTest + DECALAGE) % NOMBRE_PARTICIPANTS) + 1;
    const reponse = http.post(`${API}/auth/connexion`,
        JSON.stringify({ email: emailParticipant(numero), motDePasse: MOT_DE_PASSE }),
        { headers: { 'Content-Type': 'application/json' }, tags: { action: 'connexion', palier: palierEnCours() } });
    check(reponse, { 'connexion : 200': (r) => r.status === 200 });
    // Chaque itération est une nouvelle personne : on oublie le cookie de renouvellement.
    http.cookieJar().clear(API);
}
