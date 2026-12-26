// Comportement du frontend pour la messagerie (docs/api-messagerie.md, « Interrogations du frontend »),
// partagé par messagerie.js et mixte.js :
//   - GET /messagerie/etat toutes les 30 s, avec If-None-Match (304 = rien de nouveau) ;
//   - nouveaux messages toutes les 5 s, SEULEMENT dans la conversation ouverte, avec If-None-Match ;
//   - onglet caché : aucune requête ; au retour, /messagerie/etat tout de suite.
//
// Chaque utilisateur virtuel passe d'un « mode » à l'autre, pour 1 à 3 minutes à chaque fois :
//   - « cache »        : onglet caché (30 % du temps) ;
//   - « conversation » : une conversation ouverte à l'écran (30 % du temps) ;
//   - « navigation »   : onglet visible, sans conversation ouverte (40 % du temps).
// À un instant donné, environ 30 % des utilisateurs ont donc l'onglet caché et 30 % une
// conversation ouverte.
import exec from 'k6/execution';
import { lire, lireSiModifie, envoyer, corpsJson, auHasard, etagDe } from './commun.js';

export const PART_ONGLET_CACHE = 0.3;
export const PART_CONVERSATION_OUVERTE = 0.3;
const PHASE_MIN_SECONDES = 60;
const PHASE_MAX_SECONDES = 180;
const INTERVALLE_ETAT_MS = 30000;
const INTERVALLE_ECRITURE_MS = 30000;

const PHRASES = ['Bonjour !', 'Merci pour l\'info.', 'On se voit demain au centre ?',
    'Quelqu\'un a vu la nouvelle offre ?', 'Bon courage à tous.', 'Je regarde ça ce soir.'];

// État de ce VU, gardé entre les itérations.
const fe = {
    mode: null,
    finPhase: 0,
    versionEtat: null,
    dernierEtat: 0,
    conversations: [],
    conversation: null,
    dernierId: null,
    etagMessages: null,
    derniereEcriture: 0,
};

// Mode actuel de ce VU ; en change à la fin de la phase (durée de 1 à 3 minutes).
export function mode() {
    const maintenant = Date.now();
    if (fe.mode !== null && maintenant < fe.finPhase) {
        return fe.mode;
    }
    const precedent = fe.mode;
    const tirage = Math.random();
    if (tirage < PART_ONGLET_CACHE) {
        fe.mode = 'cache';
    } else if (tirage < PART_ONGLET_CACHE + PART_CONVERSATION_OUVERTE) {
        fe.mode = 'conversation';
    } else {
        fe.mode = 'navigation';
    }
    fe.finPhase = maintenant
        + (PHASE_MIN_SECONDES + Math.random() * (PHASE_MAX_SECONDES - PHASE_MIN_SECONDES)) * 1000;
    if (precedent === 'cache' && fe.mode !== 'cache') {
        fe.dernierEtat = 0; // l'onglet redevient visible : /messagerie/etat tout de suite
    }
    if (fe.mode !== 'conversation') {
        fe.conversation = null; // la conversation est fermée
    }
    return fe.mode;
}

export function chargerConversations() {
    const corps = corpsJson(lire('/messagerie/conversations?page=0&size=20', 'conversations'));
    fe.conversations = corps && corps.content ? corps.content.map((c) => c.id) : [];
}

// GET /messagerie/etat toutes les 30 s avec If-None-Match. Si la version change et que la liste
// des conversations est affichée (rechargerListe), la liste est rechargée.
export function etatSiBesoin(rechargerListe) {
    const maintenant = Date.now();
    if (maintenant - fe.dernierEtat < INTERVALLE_ETAT_MS) {
        return;
    }
    fe.dernierEtat = maintenant;
    const reponse = lireSiModifie('/messagerie/etat', 'etat', fe.versionEtat);
    if (reponse.status !== 200) {
        return;
    }
    const nouvelle = etagDe(reponse);
    const changee = fe.versionEtat !== null && nouvelle !== fe.versionEtat;
    fe.versionEtat = nouvelle;
    if (rechargerListe && (changee || fe.conversations.length === 0)) {
        chargerConversations();
    }
}

// Ouvre une conversation au hasard : ses 30 derniers messages, puis la lecture est marquée.
function ouvrirConversation() {
    if (fe.conversations.length === 0) {
        chargerConversations();
    }
    if (fe.conversations.length === 0) {
        return;
    }
    fe.conversation = auHasard(fe.conversations);
    fe.etagMessages = null;
    const messages = corpsJson(lire(`/messagerie/conversations/${fe.conversation}/messages`, 'historique'));
    fe.dernierId = Array.isArray(messages) && messages.length > 0 ? messages[messages.length - 1].id : null;
    marquerLu();
}

function marquerLu() {
    if (fe.conversation && fe.dernierId) {
        envoyer('POST', `/messagerie/conversations/${fe.conversation}/lecture`,
            { dernierMessageId: fe.dernierId }, 'lecture');
    }
}

// Un « tic » de 5 s dans la conversation ouverte : nouveaux messages avec If-None-Match,
// lecture marquée s'il y en a, et 5 % des utilisateurs écrivent toutes les 30 s.
export function ticConversation() {
    if (!fe.conversation) {
        ouvrirConversation();
        if (!fe.conversation) {
            return;
        }
    }
    const chemin = fe.dernierId
        ? `/messagerie/conversations/${fe.conversation}/messages?apres=${fe.dernierId}`
        : `/messagerie/conversations/${fe.conversation}/messages`;
    const reponse = lireSiModifie(chemin, 'nouveaux-messages', fe.dernierId ? fe.etagMessages : null);
    if (reponse.status === 200) {
        const nouveaux = corpsJson(reponse);
        if (Array.isArray(nouveaux) && nouveaux.length > 0) {
            // apres avance : l'ETag de l'ancienne adresse ne sert plus.
            fe.dernierId = nouveaux[nouveaux.length - 1].id;
            fe.etagMessages = null;
            marquerLu();
        } else {
            fe.etagMessages = etagDe(reponse);
        }
    }
    const ecrivain = exec.vu.idInTest % 20 === 0; // 5 % des utilisateurs écrivent
    const maintenant = Date.now();
    if (ecrivain && maintenant - fe.derniereEcriture >= INTERVALLE_ECRITURE_MS) {
        fe.derniereEcriture = maintenant;
        const envoye = corpsJson(envoyer('POST', `/messagerie/conversations/${fe.conversation}/messages`,
            { contenu: `${auHasard(PHRASES)} (test de charge)` }, 'envoi-message'));
        if (envoye && envoye.id) {
            fe.dernierId = Math.max(fe.dernierId || 0, envoye.id);
            fe.etagMessages = null;
        }
    }
}
