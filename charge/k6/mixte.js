// Usage réaliste de toute l'application : offres, messagerie, annuaire, notifications et carte,
// avec le comportement réel du frontend pour la messagerie (frontend.js) :
//   - environ 30 % des utilisateurs ont l'onglet caché : aucune requête ;
//   - environ 30 % ont une conversation ouverte : nouveaux messages toutes les 5 s avec If-None-Match ;
//   - les autres naviguent : une action tirée au hasard selon des poids, pause de 3 à 8 s entre deux ;
//   - toutes les 30 s environ (onglet visible) : GET /messagerie/etat avec If-None-Match (badges) ;
//   - toutes les 60 s environ (en navigation) : la carte des positions.
//
//   k6 run -e BASE_URL=https://IP_DU_SERVEUR:8443 mixte.js
//
// La fonction visiteMixte est réutilisée par rupture.js.
import { sleep } from 'k6';
import { optionsCommunes, seuilsCommuns, preparer, assurerSession, pause, lire, envoyer, corpsJson,
    auHasard, listeOffres, filtreFormation, rechercheMotCle, mesFormations, detailOffre } from './commun.js';
import { mode, etatSiBesoin, ticConversation } from './frontend.js';

const essai = __ENV.ESSAI === '1';

export const options = {
    ...optionsCommunes,
    scenarios: {
        mixte: {
            executor: 'ramping-vus',
            startVUs: 0,
            stages: essai
                ? [{ duration: '20s', target: 20 }, { duration: '40s', target: 20 }, { duration: '10s', target: 0 }]
                : [{ duration: '10m', target: 1000 }, { duration: '10m', target: 1000 }, { duration: '2m', target: 0 }],
            gracefulRampDown: '30s',
        },
    },
    thresholds: seuilsCommuns,
};

export function setup() {
    return preparer();
}

const NOMS = ['Ou', 'Sa', 'Ka', 'Co', 'Tr', 'Zo', 'Il', 'Ba', 'Di', 'Ni', 'Ta', 'Ya', 'So', 'Hi'];

// État de ce VU, gardé entre les itérations.
const etat = { derniereCarte: 0, conversation: null, dernierMessage: null };

function actionMessagerie() {
    const liste = corpsJson(lire('/messagerie/conversations?page=0&size=20', 'conversations'));
    const conversations = liste && liste.content ? liste.content : [];
    if (conversations.length === 0) {
        return;
    }
    etat.conversation = auHasard(conversations).id;
    const messages = corpsJson(lire(`/messagerie/conversations/${etat.conversation}/messages`, 'historique'));
    if (Array.isArray(messages) && messages.length > 0) {
        etat.dernierMessage = messages[messages.length - 1].id;
        envoyer('POST', `/messagerie/conversations/${etat.conversation}/lecture`,
            { dernierMessageId: etat.dernierMessage }, 'lecture');
    }
    if (Math.random() < 0.1) {
        envoyer('POST', `/messagerie/conversations/${etat.conversation}/messages`,
            { contenu: 'Message du test de charge' }, 'envoi-message');
    }
}

function actionAnnuaire(donnees) {
    const tirage = Math.random();
    let reponse;
    if (tirage < 0.4) {
        reponse = lire(`/membres?nom=${auHasard(NOMS)}&page=0&size=20`, 'annuaire-nom');
    } else if (tirage < 0.8) {
        reponse = lire(`/membres?formation=${auHasard(donnees.formations)}&page=0&size=20`, 'annuaire-formation');
    } else {
        reponse = lire('/membres?enLigne=true&page=0&size=20', 'annuaire-en-ligne');
    }
    const corps = corpsJson(reponse);
    const membres = corps && corps.content ? corps.content : [];
    if (membres.length > 0 && Math.random() < 0.5) {
        lire(`/membres/${auHasard(membres).id}`, 'profil');
    }
}

function actionNotifications() {
    lire('/notifications?page=0&size=20', 'notifications');
}

export function visiteMixte(donnees) {
    const debut = Date.now();
    if (mode() === 'cache') {
        sleep(5); // onglet caché : aucune requête
        return;
    }
    if (!assurerSession()) {
        pause();
        return;
    }
    etatSiBesoin(false); // badges, toutes les 30 s
    if (mode() === 'conversation') {
        ticConversation(); // un « tic » de 5 s dans la conversation ouverte
        const reste = 5 - (Date.now() - debut) / 1000;
        if (reste > 0) {
            sleep(reste);
        }
        return;
    }

    const maintenant = Date.now();
    if (maintenant - etat.derniereCarte > 60000) {
        lire('/positions?page=0&size=100', 'carte');
        etat.derniereCarte = maintenant;
    }

    // Poids : offres 50 %, messagerie 25 %, annuaire 15 %, notifications 10 %.
    const tirage = Math.random();
    if (tirage < 0.5) {
        const sous = Math.random();
        let reponse;
        if (sous < 0.3) {
            reponse = listeOffres();
        } else if (sous < 0.55) {
            reponse = rechercheMotCle();
        } else if (sous < 0.8) {
            reponse = filtreFormation(donnees);
        } else {
            reponse = mesFormations();
        }
        if (Math.random() < 0.5) {
            pause();
            detailOffre(reponse);
        }
    } else if (tirage < 0.75) {
        actionMessagerie();
    } else if (tirage < 0.9) {
        actionAnnuaire(donnees);
    } else {
        actionNotifications();
    }
    pause();
}

export default function (donnees) {
    visiteMixte(donnees);
}
