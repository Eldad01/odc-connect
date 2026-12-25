// Fonctions communes à tous les scénarios k6 du test de charge ODC CONNECT.
//
// Variables d'environnement (k6 run -e NOM=valeur) :
//   BASE_URL      adresse du serveur, par exemple https://192.168.1.20:8443 (direct)
//                 ou https://192.168.1.20:9443 (réseau « 3G » simulé par Toxiproxy)
//   MOT_DE_PASSE  mot de passe commun des comptes de test (par défaut celui de remplir.sql)
//   DECALAGE      décale les comptes utilisés (0 par défaut) : utile pour ne pas réutiliser
//                 les mêmes comptes d'un test à l'autre
import http from 'k6/http';
import { check, sleep } from 'k6';
import exec from 'k6/execution';

export const BASE_URL = (__ENV.BASE_URL || 'https://localhost:8443').replace(/\/+$/, '');
export const API = `${BASE_URL}/api`;
const MOT_DE_PASSE = __ENV.MOT_DE_PASSE || 'ChargeOdc2026!';
const DECALAGE = parseInt(__ENV.DECALAGE || '0', 10);
export const NOMBRE_PARTICIPANTS = 50000;
export const NOMBRE_OFFRES = 2000;

// Options communes : certificat auto-signé accepté, cookies gardés entre les itérations
// (le cookie de renouvellement doit survivre d'une itération à l'autre).
export const optionsCommunes = {
    insecureSkipTLSVerify: true,
    noCookiesReset: true,
    discardResponseBodies: false,
    summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

// Seuils du cahier des charges : moins de 1 % d'erreurs, 95 % des réponses en moins de 3 s,
// filtre et recherche en moins de 2 s.
export const seuilsCommuns = {
    http_req_failed: ['rate<0.01'],
    http_req_duration: ['p(95)<3000'],
    'http_req_duration{action:liste}': ['p(95)<3000'],
    'http_req_duration{action:filtre}': ['p(95)<2000'],
    'http_req_duration{action:recherche}': ['p(95)<2000'],
};

// Mots-clés présents dans les offres générées par remplir.sql.
export const MOTS_CLES = ['java', 'python', 'développeur', 'marketing', 'données', 'réseau',
    'cybersécurité', 'cloud', 'mobile', 'stage', 'angular', 'comptable', 'design', 'Ouagadougou',
    'Bobo-Dioulasso', 'Orange', 'DevOps', 'formation', 'agritech', 'énergie solaire'];

export function auHasard(tableau) {
    return tableau[Math.floor(Math.random() * tableau.length)];
}

export function entier(min, max) {
    return min + Math.floor(Math.random() * (max - min + 1));
}

// Pause « humaine » de 3 à 8 secondes entre deux actions.
export function pause() {
    sleep(3 + Math.random() * 5);
}

// Numéro de compte (1 à 50 000) propre à chaque utilisateur virtuel : deux utilisateurs
// virtuels n'utilisent jamais le même compte (jusqu'à 50 000 utilisateurs virtuels).
export function numeroCompte(numeroVu) {
    return ((numeroVu - 1 + DECALAGE) % NOMBRE_PARTICIPANTS) + 1;
}

export function emailParticipant(numero) {
    return `participant${numero}@charge.odc`;
}

// ---- Session de l'utilisateur virtuel (une par VU, gardée entre les itérations) ----------
const session = { jeton: null, expireA: 0, numero: 0 };

function enregistrer(reponse) {
    const corps = reponse.json();
    session.jeton = corps.jetonAcces;
    session.expireA = Date.now() + (corps.expireDans || 900) * 1000;
}

export function connecter(email, tags = { action: 'connexion' }) {
    const reponse = http.post(`${API}/auth/connexion`,
        JSON.stringify({ email, motDePasse: MOT_DE_PASSE }),
        { headers: { 'Content-Type': 'application/json' }, tags });
    const ok = check(reponse, { 'connexion : 200': (r) => r.status === 200 });
    if (ok) {
        enregistrer(reponse);
    } else {
        session.jeton = null;
    }
    return reponse;
}

// Renouvelle le jeton d'accès avec le cookie HttpOnly (comme le frontend Angular).
export function renouveler() {
    const reponse = http.post(`${API}/auth/renouvellement`, null, { tags: { action: 'renouvellement' } });
    const ok = check(reponse, { 'renouvellement : 200': (r) => r.status === 200 });
    if (ok) {
        enregistrer(reponse);
    } else {
        session.jeton = null;
    }
    return ok;
}

// Garantit une session valide pour ce VU : première connexion, puis renouvellement
// 2 minutes avant l'expiration du jeton (15 minutes), puis nouvelle connexion en dernier recours.
export function assurerSession(email) {
    if (!session.jeton) {
        connecter(email || emailParticipant(numeroCompte(exec.vu.idInTest)));
        return session.jeton !== null;
    }
    if (session.expireA - Date.now() < 120 * 1000) {
        if (!renouveler()) {
            connecter(email || emailParticipant(numeroCompte(exec.vu.idInTest)));
        }
    }
    return session.jeton !== null;
}

function entetes(json) {
    const h = { Authorization: `Bearer ${session.jeton}` };
    if (json) {
        h['Content-Type'] = 'application/json';
    }
    return h;
}

function apresAppel(reponse, action) {
    if (reponse.status === 401) {
        // Jeton refusé : on repartira d'une nouvelle connexion à la prochaine action.
        session.jeton = null;
    }
    check(reponse, { [`${action} : réponse 2xx`]: (r) => r.status >= 200 && r.status < 300 });
    return reponse;
}

export function lire(chemin, action) {
    return apresAppel(http.get(`${API}${chemin}`, { headers: entetes(false), tags: { action } }), action);
}

export function envoyer(methode, chemin, corps, action) {
    const reponse = http.request(methode, `${API}${chemin}`,
        corps === null ? null : JSON.stringify(corps),
        { headers: entetes(corps !== null), tags: { action } });
    return apresAppel(reponse, action);
}

export function corpsJson(reponse) {
    try {
        return reponse.json();
    } catch (e) {
        return null;
    }
}

// À appeler dans setup() : récupère les identifiants des formations avec un compte de test.
export function preparer() {
    const reponseConnexion = http.post(`${API}/auth/connexion`,
        JSON.stringify({ email: 'admin1@charge.odc', motDePasse: MOT_DE_PASSE }),
        { headers: { 'Content-Type': 'application/json' }, tags: { action: 'preparation' } });
    if (reponseConnexion.status !== 200) {
        throw new Error(`Connexion impossible avec admin1@charge.odc (code ${reponseConnexion.status}) : `
            + 'la base odc_charge est-elle remplie et BASE_URL est-elle juste ?');
    }
    const jeton = reponseConnexion.json().jetonAcces;
    const reponse = http.get(`${API}/formations`,
        { headers: { Authorization: `Bearer ${jeton}` }, tags: { action: 'preparation' } });
    const corps = reponse.json();
    const liste = Array.isArray(corps) ? corps : (corps.content || []);
    return { formations: liste.map((f) => f.id) };
}

// ---- Actions « offres » réutilisées par plusieurs scénarios -----------------------------
export function listeOffres() {
    return lire(`/offres?page=${entier(0, 4)}&size=20`, 'liste');
}

export function filtreFormation(donnees) {
    const formation = auHasard(donnees.formations);
    return lire(`/offres?formation=${formation}&page=0&size=20`, 'filtre');
}

export function rechercheMotCle() {
    return lire(`/offres?motCle=${encodeURIComponent(auHasard(MOTS_CLES))}&page=0&size=20`, 'recherche');
}

export function mesFormations() {
    return lire('/offres?mesFormations=true&page=0&size=20', 'mes-formations');
}

// Détail d'une offre vue dans la liste qui vient d'être reçue (ou d'une offre au hasard).
export function detailOffre(reponseListe) {
    const corps = reponseListe ? corpsJson(reponseListe) : null;
    const offres = corps && corps.content ? corps.content : [];
    if (offres.length > 0) {
        return lire(`/offres/${auHasard(offres).id}`, 'detail');
    }
    return null;
}
