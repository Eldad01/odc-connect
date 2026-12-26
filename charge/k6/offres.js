// Scénario principal du cahier des charges : 1 000 participants connectés qui consultent les offres.
// Montée progressive jusqu'à 1 000 utilisateurs en 10 minutes, maintien 10 minutes, descente.
//
//   k6 run -e BASE_URL=https://IP_DU_SERVEUR:8443 offres.js
//
// Pour un essai rapide : k6 run -e BASE_URL=... -e ESSAI=1 offres.js (20 utilisateurs, 1 minute).
import { optionsCommunes, seuilsCommuns, preparer, assurerSession, pause, listeOffres,
    filtreFormation, rechercheMotCle, mesFormations, detailOffre } from './commun.js';

const essai = __ENV.ESSAI === '1';

export const options = {
    ...optionsCommunes,
    scenarios: {
        offres: {
            executor: 'ramping-vus',
            startVUs: 0,
            stages: essai
                ? [{ duration: '20s', target: 20 }, { duration: '30s', target: 20 }, { duration: '10s', target: 0 }]
                : [{ duration: '10m', target: 1000 }, { duration: '10m', target: 1000 }, { duration: '2m', target: 0 }],
            gracefulRampDown: '30s',
        },
    },
    thresholds: {
        ...seuilsCommuns,
        'http_req_duration{type:consultation,action:detail}': ['p(95)<3000'],
        'http_req_duration{type:consultation,action:mes-formations}': ['p(95)<2000'],
    },
};

export function setup() {
    return preparer();
}

// Une itération = une petite visite : la liste, puis une recherche, un filtre ou « mes formations »,
// puis parfois le détail d'une offre. Une pause de 3 à 8 s sépare chaque action.
export default function (donnees) {
    if (!assurerSession()) {
        pause();
        return;
    }
    const liste = listeOffres();
    pause();

    const tirage = Math.random();
    let resultat;
    if (tirage < 0.35) {
        resultat = rechercheMotCle();
    } else if (tirage < 0.7) {
        resultat = filtreFormation(donnees);
    } else {
        resultat = mesFormations();
    }
    pause();

    if (Math.random() < 0.6) {
        detailOffre(resultat || liste);
        pause();
    }
}
