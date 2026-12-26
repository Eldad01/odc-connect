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
import { Counter, Rate } from 'k6/metrics';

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
    // Étiquettes système par défaut, SANS « url » : chaque adresse contient un identifiant ou une
    // valeur différente, ce qui créait plus de 100 000 séries de mesures. Les requêtes sont
    // regroupées par l'étiquette « name » (par exemple /offres/{id}), voir nomGroupe().
    systemTags: ['proto', 'subproto', 'status', 'method', 'name', 'group', 'check', 'error', 'error_code',
        'tls_version', 'scenario', 'service', 'expected_response'],
};

// Chaque requête porte un tag « type » : « connexion » pour /auth/* (connexion, renouvellement),
// « consultation » pour tout le reste, « preparation » pour setup().
//
// Seuils du cahier des charges, jugés sur les CONSULTATIONS (1 000 utilisateurs déjà connectés) :
// moins de 1 % d'erreurs, 95 % des réponses en moins de 3 s, liste en moins de 3 s,
// filtre et recherche en moins de 2 s.
// La connexion a ses propres mesures : connexions_echouees (moins de 1 %) et, pour information
// seulement, la durée des connexions (seuil non bloquant).
export const seuilsConsultation = {
    'http_req_failed{type:consultation}': ['rate<0.01'],
    'http_req_duration{type:consultation}': ['p(95)<3000'],
    'http_req_duration{type:consultation,action:liste}': ['p(95)<3000'],
    'http_req_duration{type:consultation,action:filtre}': ['p(95)<2000'],
    'http_req_duration{type:consultation,action:recherche}': ['p(95)<2000'],
};

export const seuilsConnexion = {
    connexions_echouees: ['rate<0.01'],
    // Information seulement : n'arrête pas le test (les 503 suivis d'un réessai allongent la durée).
    'http_req_duration{type:connexion}': [{ threshold: 'p(95)<3000', abortOnFail: false }],
};

export const seuilsCommuns = { ...seuilsConsultation, ...seuilsConnexion };

// Réponses 304 « rien de nouveau » (interrogations avec If-None-Match) : ce sont des réussites.
export const reponses304 = new Counter('reponses_304');

// Connexions mises en attente par un 503 (réessayées ensuite) et connexions définitivement ratées.
export const connexionsReportees = new Counter('connexions_reportees');
export const connexionsEchouees = new Rate('connexions_echouees');

// Pour les seules requêtes de connexion, un 503 (trop de connexions en même temps, avec
// Retry-After) est une réponse attendue : elle est réessayée et ne compte pas comme erreur.
const reponsesConnexionAttendues = http.expectedStatuses(200, 503);
const ESSAIS_CONNEXION = 6;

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

// Connexion avec réessai, comme le fera le frontend : après un 503, on attend la durée de
// l'en-tête Retry-After (5 s par défaut) plus 0 à 2 s au hasard, jusqu'à 6 essais en tout.
export function connecter(email, tags = { action: 'connexion' }) {
    let reponse;
    for (let essai = 1; essai <= ESSAIS_CONNEXION; essai++) {
        reponse = http.post(`${API}/auth/connexion`,
            JSON.stringify({ email, motDePasse: MOT_DE_PASSE }),
            {
                headers: { 'Content-Type': 'application/json' },
                tags: { ...tags, type: 'connexion' },
                responseCallback: reponsesConnexionAttendues,
            });
        if (reponse.status !== 503 || essai === ESSAIS_CONNEXION) {
            break;
        }
        connexionsReportees.add(1);
        const attente = parseInt(reponse.headers['Retry-After'] || '5', 10);
        sleep((isNaN(attente) ? 5 : attente) + Math.random() * 2);
    }
    const ok = check(reponse, { 'connexion : 200': (r) => r.status === 200 });
    connexionsEchouees.add(!ok);
    if (ok) {
        enregistrer(reponse);
    } else {
        session.jeton = null;
    }
    return reponse;
}

// Renouvelle le jeton d'accès avec le cookie HttpOnly (comme le frontend Angular).
export function renouveler() {
    const reponse = http.post(`${API}/auth/renouvellement`, null,
        { tags: { action: 'renouvellement', type: 'connexion' } });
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

// Nom regroupé d'une adresse, pour l'étiquette « name » : identifiants remplacés par {id},
// valeurs des paramètres retirées. /offres/123 -> /offres/{id} ;
// /messagerie/conversations/12/messages?apres=345 -> /messagerie/conversations/{id}/messages?apres
export function nomGroupe(chemin) {
    const [adresse, requete] = chemin.split('?');
    const nom = adresse.replace(/\/\d+(?=\/|$)/g, '/{id}');
    if (!requete) {
        return nom;
    }
    const cles = requete.split('&').map((paire) => paire.split('=')[0]).sort();
    return `${nom}?${cles.join('&')}`;
}

function etiquettes(chemin, action) {
    return { action, type: 'consultation', name: nomGroupe(chemin) };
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
    return apresAppel(http.get(`${API}${chemin}`,
        { headers: entetes(false), tags: etiquettes(chemin, action) }), action);
}

// Lecture avec If-None-Match (comme le frontend) : 304 = rien de nouveau, compté comme une réussite.
export function lireSiModifie(chemin, action, etag) {
    const headers = entetes(false);
    if (etag) {
        headers['If-None-Match'] = etag;
    }
    const reponse = http.get(`${API}${chemin}`, { headers, tags: etiquettes(chemin, action) });
    if (reponse.status === 401) {
        session.jeton = null;
    }
    if (reponse.status === 304) {
        reponses304.add(1, { action });
    }
    check(reponse, {
        [`${action} : réponse 2xx ou 304`]: (r) => (r.status >= 200 && r.status < 300) || r.status === 304,
    });
    return reponse;
}

// Valeur de l'en-tête ETag d'une réponse (null s'il n'y en a pas).
export function etagDe(reponse) {
    for (const nom of Object.keys(reponse.headers || {})) {
        if (nom.toLowerCase() === 'etag') {
            return reponse.headers[nom];
        }
    }
    return null;
}

export function envoyer(methode, chemin, corps, action) {
    const reponse = http.request(methode, `${API}${chemin}`,
        corps === null ? null : JSON.stringify(corps),
        { headers: entetes(corps !== null), tags: etiquettes(chemin, action) });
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
        { headers: { 'Content-Type': 'application/json' }, tags: { action: 'preparation', type: 'preparation' } });
    if (reponseConnexion.status !== 200) {
        throw new Error(`Connexion impossible avec admin1@charge.odc (code ${reponseConnexion.status}) : `
            + 'la base odc_charge est-elle remplie et BASE_URL est-elle juste ?');
    }
    const jeton = reponseConnexion.json().jetonAcces;
    const reponse = http.get(`${API}/formations`,
        { headers: { Authorization: `Bearer ${jeton}` }, tags: { action: 'preparation', type: 'preparation' } });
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
