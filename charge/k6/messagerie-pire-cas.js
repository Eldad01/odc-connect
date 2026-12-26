// PIRE CAS de la messagerie (ancien scénario « messagerie », comportement inchangé) :
// les 1 000 utilisateurs ont TOUS une conversation ouverte et l'onglet visible, en permanence :
//   - nouveaux messages de la conversation ouverte toutes les 5 s (paramètre apres, sans If-None-Match) ;
//   - liste des conversations et badge des non-lus toutes les 30 s ;
//   - 5 % des utilisateurs écrivent (environ un message toutes les 30 s) ;
//   - la lecture est marquée quand de nouveaux messages arrivent.
// Le frontend réel en fait beaucoup moins : voir messagerie.js.
//
//   k6 run -e BASE_URL=https://IP_DU_SERVEUR:8443 messagerie-pire-cas.js
import { sleep } from 'k6';
import exec from 'k6/execution';
import { optionsCommunes, seuilsConnexion, assurerSession, lire, envoyer, corpsJson, auHasard } from './commun.js';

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
        'http_req_duration{type:consultation,action:nouveaux-messages}': ['p(95)<1000'],
        'http_req_duration{type:consultation,action:conversations}': ['p(95)<3000'],
        ...seuilsConnexion,
        'http_req_duration{action:envoi-message}': ['p(95)<2000'],
    },
};

const PHRASES = ['Bonjour !', 'Merci pour l\'info.', 'On se voit demain au centre ?',
    'Quelqu\'un a vu la nouvelle offre ?', 'Bon courage à tous.', 'Je regarde ça ce soir.'];

// État de la messagerie de ce VU (gardé entre les itérations).
const etat = { conversations: [], conversationOuverte: null, dernierId: null, tic: 0, ecrivain: false };

function chargerConversations() {
    const corps = corpsJson(lire('/messagerie/conversations?page=0&size=20', 'conversations'));
    etat.conversations = corps && corps.content ? corps.content.map((c) => c.id) : [];
    lire('/messagerie/non-lus', 'badge-messages');
}

function ouvrirConversation() {
    if (etat.conversations.length === 0) {
        etat.conversationOuverte = null;
        return;
    }
    etat.conversationOuverte = auHasard(etat.conversations);
    const messages = corpsJson(lire(`/messagerie/conversations/${etat.conversationOuverte}/messages`, 'historique'));
    etat.dernierId = Array.isArray(messages) && messages.length > 0 ? messages[messages.length - 1].id : null;
    marquerLu();
}

function marquerLu() {
    if (etat.conversationOuverte && etat.dernierId) {
        envoyer('POST', `/messagerie/conversations/${etat.conversationOuverte}/lecture`,
            { dernierMessageId: etat.dernierId }, 'lecture');
    }
}

// Une itération = un « tic » de 5 secondes du frontend.
export default function () {
    const debut = Date.now();
    if (!assurerSession()) {
        sleep(5);
        return;
    }
    if (etat.tic === 0) {
        etat.ecrivain = exec.vu.idInTest % 20 === 0; // 5 % des utilisateurs écrivent
        chargerConversations();
        ouvrirConversation();
    } else if (etat.tic % 6 === 0) {
        chargerConversations(); // toutes les 30 s
        if (Math.random() < 0.2) {
            ouvrirConversation(); // on change parfois de conversation
        }
    }

    if (etat.conversationOuverte) {
        const chemin = etat.dernierId
            ? `/messagerie/conversations/${etat.conversationOuverte}/messages?apres=${etat.dernierId}`
            : `/messagerie/conversations/${etat.conversationOuverte}/messages`;
        const nouveaux = corpsJson(lire(chemin, 'nouveaux-messages'));
        if (Array.isArray(nouveaux) && nouveaux.length > 0) {
            etat.dernierId = nouveaux[nouveaux.length - 1].id;
            marquerLu();
        }
        if (etat.ecrivain && etat.tic % 6 === 3) {
            const envoye = corpsJson(envoyer('POST', `/messagerie/conversations/${etat.conversationOuverte}/messages`,
                { contenu: `${auHasard(PHRASES)} (test de charge)` }, 'envoi-message'));
            if (envoye && envoye.id) {
                etat.dernierId = Math.max(etat.dernierId || 0, envoye.id);
            }
        }
    }
    etat.tic += 1;

    const reste = 5 - (Date.now() - debut) / 1000;
    if (reste > 0) {
        sleep(reste);
    }
}
