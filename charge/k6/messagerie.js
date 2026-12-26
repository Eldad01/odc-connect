// 1 000 utilisateurs sur la page de la messagerie, avec le comportement RÉEL du frontend
// (docs/api-messagerie.md, « Interrogations du frontend », et frontend.js) :
//   - GET /messagerie/etat toutes les 30 s avec If-None-Match (304 = rien de nouveau) ;
//     la liste des conversations est rechargée seulement quand la version change ;
//   - environ 30 % des utilisateurs ont une conversation ouverte : nouveaux messages toutes
//     les 5 s avec If-None-Match, lecture marquée quand il en arrive ;
//   - environ 30 % ont l'onglet caché : aucune requête ;
//   - 5 % des utilisateurs écrivent (un message toutes les 30 s quand leur conversation est ouverte).
// Le pire cas (tout le monde interroge tout, tout le temps) est dans messagerie-pire-cas.js.
//
//   k6 run -e BASE_URL=https://IP_DU_SERVEUR:8443 messagerie.js
import { sleep } from 'k6';
import { optionsCommunes, seuilsConnexion, assurerSession } from './commun.js';
import { mode, etatSiBesoin, ticConversation } from './frontend.js';

const essai = __ENV.ESSAI === '1';

export const options = {
    ...optionsCommunes,
    scenarios: {
        messagerie: {
            executor: 'ramping-vus',
            startVUs: 0,
            stages: essai
                ? [{ duration: '20s', target: 20 }, { duration: '40s', target: 20 }, { duration: '10s', target: 0 }]
                : [{ duration: '10m', target: 1000 }, { duration: '10m', target: 1000 }, { duration: '2m', target: 0 }],
            gracefulRampDown: '10s',
        },
    },
    thresholds: {
        'http_req_failed{type:consultation}': ['rate<0.01'],
        'http_req_duration{type:consultation}': ['p(95)<3000'],
        'http_req_duration{type:consultation,action:etat}': ['p(95)<1000'],
        'http_req_duration{type:consultation,action:nouveaux-messages}': ['p(95)<1000'],
        'http_req_duration{type:consultation,action:conversations}': ['p(95)<3000'],
        ...seuilsConnexion,
        'http_req_duration{action:envoi-message}': ['p(95)<2000'],
    },
};

// Une itération = un « tic » de 5 secondes du frontend.
export default function () {
    const debut = Date.now();
    if (mode() === 'cache') {
        sleep(5); // onglet caché : aucune requête
        return;
    }
    if (!assurerSession()) {
        sleep(5);
        return;
    }
    etatSiBesoin(true);
    if (mode() === 'conversation') {
        ticConversation();
    }
    const reste = 5 - (Date.now() - debut) / 1000;
    if (reste > 0) {
        sleep(reste);
    }
}
