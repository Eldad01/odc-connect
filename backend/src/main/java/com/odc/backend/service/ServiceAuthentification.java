package com.odc.backend.service;

import java.security.Principal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.ConnexionRequete;
import com.odc.backend.dto.JetonAccesReponse;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.TypeJeton;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.AccesRefuseException;
import com.odc.backend.exception.CompteBloqueException;
import com.odc.backend.exception.ConnexionRefuseeException;
import com.odc.backend.exception.LienExpireException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.securite.ServiceJetonAcces;

/**
 * Connexion, renouvellement de la session et déconnexion (section 4.2, RG 01, RG 04).
 * <ul>
 * <li>Après 5 échecs de connexion en 15 minutes, le compte est bloqué 15 minutes ;
 * une connexion réussie remet le compteur et la date du premier échec à zéro.</li>
 * <li>Jeton d'accès JWT de 15 minutes, renvoyé dans le corps de la réponse.</li>
 * <li>Jeton de renouvellement de 7 jours (type RAFRAICHISSEMENT), à usage unique :
 * il est remplacé à chaque renouvellement. Le contrôleur le place dans un cookie.</li>
 * <li>« Se souvenir de moi » décoché (seSouvenirDeMoi = false), et connexion
 * automatique après une inscription : session courte de 12 heures au plus, dans un
 * cookie de session (voir JetonsSessionCourte).</li>
 * <li>Le calcul BCrypt (environ 0,3 s de processeur) se fait hors de toute
 * transaction : aucune connexion à la base n'est tenue pendant ce temps, sinon
 * quelques connexions simultanées videraient le réservoir de connexions et
 * bloqueraient toute l'application.</li>
 * </ul>
 */
@Service
public class ServiceAuthentification {

    static final String MESSAGE_IDENTIFIANTS = "Adresse e-mail ou mot de passe incorrect.";
    static final String MESSAGE_SESSION = "Votre session a expiré : reconnectez-vous.";
    static final String MESSAGE_COMPTE_INACTIF = "Votre compte n'est pas actif. Contactez un administrateur.";
    static final String MESSAGE_COMPTE_BLOQUE = "Compte bloqué pendant 15 minutes après 5 échecs de connexion. "
            + "Réessayez plus tard ou utilisez « Mot de passe oublié ».";

    /** Section 4.2 : 5 échecs en 15 minutes bloquent le compte pendant 15 minutes. */
    static final int ECHECS_AVANT_BLOCAGE = 5;
    static final Duration FENETRE_ECHECS = Duration.ofMinutes(15);
    static final Duration DUREE_BLOCAGE = Duration.ofMinutes(15);

    private static final Logger journal = LoggerFactory.getLogger(ServiceAuthentification.class);

    /** Résultat d'une connexion : la réponse JSON et le jeton à mettre dans le cookie. */
    public record SessionOuverte(JetonAccesReponse acces, String jetonRenouvellement, Duration dureeCookie) {

        /** Session de 7 jours (comportement d'origine) : cookie de 7 jours. */
        public SessionOuverte(JetonAccesReponse acces, String jetonRenouvellement) {
            this(acces, jetonRenouvellement, DUREE_SESSION_LONGUE);
        }

        /** Vrai pour une session courte : le cookie est un cookie de session, sans durée. */
        public boolean cookieDeSession() {
            return dureeCookie == null;
        }
    }

    /** Durée du cookie d'une session « Se souvenir de moi » (ou sans choix) : 7 jours. */
    public static final Duration DUREE_SESSION_LONGUE = Duration.ofDays(7);

    /** Résultat d'un échec enregistré : simple échec, ou compte qui vient d'être (ou était déjà) bloqué. */
    private enum ResultatEchec {
        ECHEC_COMPTE, COMPTE_BLOQUE
    }

    private final UtilisateurDepot utilisateurDepot;
    private final PasswordEncoder encodeurMotDePasse;
    private final ServiceJeton serviceJeton;
    private final ServiceJetonAcces serviceJetonAcces;
    private final ServiceUtilisateurConnecte serviceUtilisateurConnecte;
    private final Clock horloge;
    /** Jetons des sessions courtes (« Se souvenir de moi » décoché) ; absent dans certains tests unitaires. */
    private final JetonsSessionCourte sessionsCourtes;
    /** Transaction courte en lecture seule : lecture du compte avant le calcul BCrypt. */
    private final TransactionTemplate transactionLecture;
    /** Transaction courte d'écriture : résultat de la connexion, après le calcul BCrypt. */
    private final TransactionTemplate transactionEcriture;

    /**
     * Empreinte BCrypt sans compte associé : elle est vérifiée quand l'adresse est
     * inconnue, pour que la réponse prenne autant de temps (on ne devine pas les comptes).
     */
    private final String empreinteFactice;

    public ServiceAuthentification(UtilisateurDepot utilisateurDepot,
            PasswordEncoder encodeurMotDePasse,
            ServiceJeton serviceJeton,
            ServiceJetonAcces serviceJetonAcces,
            ServiceUtilisateurConnecte serviceUtilisateurConnecte,
            Clock horloge,
            PlatformTransactionManager gestionnaireTransactions) {
        this(utilisateurDepot, encodeurMotDePasse, serviceJeton, serviceJetonAcces, serviceUtilisateurConnecte,
                horloge, gestionnaireTransactions, null);
    }

    @Autowired
    public ServiceAuthentification(UtilisateurDepot utilisateurDepot,
            PasswordEncoder encodeurMotDePasse,
            ServiceJeton serviceJeton,
            ServiceJetonAcces serviceJetonAcces,
            ServiceUtilisateurConnecte serviceUtilisateurConnecte,
            Clock horloge,
            PlatformTransactionManager gestionnaireTransactions,
            JetonsSessionCourte sessionsCourtes) {
        this.sessionsCourtes = sessionsCourtes;
        this.utilisateurDepot = utilisateurDepot;
        this.encodeurMotDePasse = encodeurMotDePasse;
        this.serviceJeton = serviceJeton;
        this.serviceJetonAcces = serviceJetonAcces;
        this.serviceUtilisateurConnecte = serviceUtilisateurConnecte;
        this.horloge = horloge;
        this.transactionLecture = new TransactionTemplate(gestionnaireTransactions);
        this.transactionLecture.setReadOnly(true);
        this.transactionEcriture = new TransactionTemplate(gestionnaireTransactions);
        this.empreinteFactice = encodeurMotDePasse.encode("mot-de-passe-factice-odc");
    }

    /**
     * Vérifie l'adresse et le mot de passe (BCrypt). Même message d'erreur si
     * l'adresse est inconnue ou si le mot de passe est faux. Seul un compte ACTIF
     * peut se connecter. Un compte bloqué est refusé avant de regarder le mot de
     * passe : la réponse ne dit pas s'il était juste.
     * <p>
     * Trois étapes, pour ne tenir aucune connexion à la base pendant BCrypt :
     * <ol>
     * <li>lecture du compte dans une transaction courte en lecture seule ;</li>
     * <li>calcul BCrypt hors de toute transaction (même calcul si l'adresse est
     * inconnue, pour le même temps de réponse) ;</li>
     * <li>enregistrement du résultat dans une seconde transaction courte, sur le
     * compte relu et verrouillé : échec compté, ou compteur remis à zéro et jeton de
     * renouvellement créé. Cette transaction est validée avant de renvoyer l'erreur :
     * l'échec reste enregistré.</li>
     * </ol>
     * Pas de @Transactional ici : la méthode ne doit pas ouvrir de transaction autour de BCrypt.
     */
    public SessionOuverte connecter(ConnexionRequete requete) {
        // 1. Lecture courte (le compte lu n'est plus rattaché à la base ensuite)
        Utilisateur lu = transactionLecture.execute(statut ->
                utilisateurDepot.findByEmailIgnoreCase(requete.email().trim()).orElse(null));

        if (lu != null && estBloque(lu, LocalDateTime.now(horloge))) {
            throw new CompteBloqueException(MESSAGE_COMPTE_BLOQUE);
        }

        // 2. BCrypt, sans transaction ni connexion à la base
        boolean motDePasseCorrect = motDePasseCorrect(lu, requete.motDePasse());

        if (!motDePasseCorrect) {
            if (lu != null) {
                // 3. Échec enregistré et validé, puis erreur renvoyée
                ResultatEchec resultat = transactionEcriture.execute(statut -> enregistrerEchec(lu.getId()));
                if (resultat == ResultatEchec.COMPTE_BLOQUE) {
                    throw new CompteBloqueException(MESSAGE_COMPTE_BLOQUE);
                }
            }
            throw new ConnexionRefuseeException(MESSAGE_IDENTIFIANTS);
        }
        if (lu.getStatut() != StatutCompte.ACTIF) {
            throw new AccesRefuseException(MESSAGE_COMPTE_INACTIF);
        }

        // 3. Connexion réussie : compteur remis à zéro et jetons créés
        // « Se souvenir de moi » : seul false donne une session courte ; absent = 7 jours comme avant
        boolean sessionCourte = Boolean.FALSE.equals(requete.seSouvenirDeMoi());
        return transactionEcriture.execute(statut -> ouvrirSessionApresConnexion(lu.getId(), sessionCourte));
    }

    /**
     * Seconde transaction d'une connexion réussie. Le compte est relu et verrouillé :
     * s'il a été bloqué ou désactivé entre-temps (connexion simultanée), il est refusé.
     */
    private SessionOuverte ouvrirSessionApresConnexion(Long id, boolean sessionCourte) {
        Utilisateur utilisateur = compteVerrouille(id);
        if (estBloque(utilisateur, LocalDateTime.now(horloge))) {
            throw new CompteBloqueException(MESSAGE_COMPTE_BLOQUE);
        }
        if (utilisateur.getStatut() != StatutCompte.ACTIF) {
            throw new AccesRefuseException(MESSAGE_COMPTE_INACTIF);
        }
        // Le compteur et la date du premier échec repartent de zéro
        utilisateur.setNombreEchecs(0);
        utilisateur.setDatePremierEchec(null);
        utilisateur.setBloqueJusqua(null);
        journal.info("Connexion réussie : utilisateur id {}", utilisateur.getId());
        return sessionCourte ? ouvrirSession(utilisateur, sessionsCourtes.finNouvelleSession()) : ouvrirSession(utilisateur);
    }

    private Utilisateur compteVerrouille(Long id) {
        return utilisateurDepot.trouverPourMiseAJour(id)
                .orElseThrow(() -> new ConnexionRefuseeException(MESSAGE_IDENTIFIANTS));
    }

    /**
     * Échange le jeton de renouvellement du cookie contre un nouveau jeton
     * d'accès et un nouveau jeton de renouvellement (l'ancien ne sert plus).
     * Une session courte garde sa date de fin d'origine : elle ne devient jamais
     * une session de 7 jours, et son cookie reste un cookie de session.
     */
    @Transactional
    public SessionOuverte renouveler(String jetonRenouvellement) {
        if (jetonRenouvellement == null || jetonRenouvellement.isBlank()) {
            throw new ConnexionRefuseeException(MESSAGE_SESSION);
        }
        // Date de fin d'une session courte, lue avant que le jeton ne soit consommé
        LocalDateTime finSessionCourte = JetonsSessionCourte.estCourte(jetonRenouvellement) && sessionsCourtes != null
                ? sessionsCourtes.fin(jetonRenouvellement).orElse(null)
                : null;
        Utilisateur utilisateur;
        try {
            utilisateur = serviceJeton.consommerJeton(jetonRenouvellement, TypeJeton.RAFRAICHISSEMENT);
        } catch (RequeteInvalideException | LienExpireException e) {
            throw new ConnexionRefuseeException(MESSAGE_SESSION);
        }
        if (utilisateur.getStatut() != StatutCompte.ACTIF) {
            throw new ConnexionRefuseeException(MESSAGE_SESSION);
        }
        return finSessionCourte != null ? ouvrirSession(utilisateur, finSessionCourte) : ouvrirSession(utilisateur);
    }

    /** Invalide tous les jetons de renouvellement de l'utilisateur connecté. */
    @Transactional
    public void deconnecter(Principal principal) {
        Utilisateur utilisateur = serviceUtilisateurConnecte.utilisateur(principal);
        serviceJeton.invaliderJetons(utilisateur, TypeJeton.RAFRAICHISSEMENT);
        journal.info("Déconnexion : utilisateur id {}", utilisateur.getId());
    }

    private static boolean estBloque(Utilisateur utilisateur, LocalDateTime maintenant) {
        return utilisateur.getBloqueJusqua() != null && utilisateur.getBloqueJusqua().isAfter(maintenant);
    }

    /**
     * Compte un échec de connexion.
     * <ul>
     * <li>Premier échec, ou premier échec enregistré il y a plus de 15 minutes :
     * le compteur repart à 1 et la date du premier échec prend l'heure actuelle.</li>
     * <li>5e échec dans les 15 minutes : le compte est bloqué 15 minutes, et le
     * compteur et la date repartent de zéro pour la fin du blocage.</li>
     * </ul>
     * Appelée dans la transaction d'écriture ; elle ne lève pas d'exception, pour
     * que l'échec soit validé avant que l'erreur ne soit renvoyée.
     */
    private ResultatEchec enregistrerEchec(Long id) {
        // Compte verrouillé : les échecs simultanés sont comptés l'un après l'autre
        Utilisateur utilisateur = compteVerrouille(id);
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        if (estBloque(utilisateur, maintenant)) {
            // Bloqué par un échec simultané : même réponse que pour un compte déjà bloqué
            return ResultatEchec.COMPTE_BLOQUE;
        }

        LocalDateTime premierEchec = utilisateur.getDatePremierEchec();
        boolean nouvelleSerie = premierEchec == null || utilisateur.getNombreEchecs() == 0
                || maintenant.isAfter(premierEchec.plus(FENETRE_ECHECS));
        if (nouvelleSerie) {
            utilisateur.setNombreEchecs(1);
            utilisateur.setDatePremierEchec(maintenant);
            return ResultatEchec.ECHEC_COMPTE;
        }

        int echecs = utilisateur.getNombreEchecs() + 1;
        if (echecs < ECHECS_AVANT_BLOCAGE) {
            utilisateur.setNombreEchecs(echecs);
            return ResultatEchec.ECHEC_COMPTE;
        }
        utilisateur.setNombreEchecs(0);
        utilisateur.setDatePremierEchec(null);
        utilisateur.setBloqueJusqua(maintenant.plus(DUREE_BLOCAGE));
        journal.warn("Compte bloqué {} minutes après {} échecs de connexion : utilisateur id {}",
                DUREE_BLOCAGE.toMinutes(), ECHECS_AVANT_BLOCAGE, utilisateur.getId());
        return ResultatEchec.COMPTE_BLOQUE;
    }

    private boolean motDePasseCorrect(Utilisateur utilisateur, String motDePasse) {
        boolean aUnMotDePasse = utilisateur != null && utilisateur.getMotDePasse() != null;
        String empreinte = aUnMotDePasse ? utilisateur.getMotDePasse() : empreinteFactice;
        boolean correspond = encodeurMotDePasse.matches(motDePasse, empreinte);
        return aUnMotDePasse && correspond;
    }

    /**
     * Ouvre la session d'un compte qui vient d'être créé par un lien d'invitation :
     * même jeton d'accès qu'une connexion, et une session courte (12 heures, cookie
     * de session), comme une connexion avec « Se souvenir de moi » décoché. Appelée
     * dans la transaction de l'inscription (elle s'y joint).
     */
    public SessionOuverte ouvrirSessionApresInscription(Long utilisateurId) {
        return transactionEcriture.execute(statut ->
                ouvrirSession(compteVerrouille(utilisateurId), sessionsCourtes.finNouvelleSession()));
    }

    private SessionOuverte ouvrirSession(Utilisateur utilisateur) {
        String renouvellement = serviceJeton.creerJeton(utilisateur, TypeJeton.RAFRAICHISSEMENT);
        return new SessionOuverte(jetonAcces(utilisateur), renouvellement);
    }

    /** Session courte qui se termine à la date donnée ; le cookie est un cookie de session. */
    private SessionOuverte ouvrirSession(Utilisateur utilisateur, LocalDateTime fin) {
        String renouvellement = sessionsCourtes.creer(utilisateur, fin);
        return new SessionOuverte(jetonAcces(utilisateur), renouvellement, null);
    }

    private JetonAccesReponse jetonAcces(Utilisateur utilisateur) {
        return new JetonAccesReponse(
                serviceJetonAcces.creer(utilisateur),
                "Bearer",
                ServiceJetonAcces.DUREE.toSeconds(),
                utilisateur.getRole(),
                utilisateur.getPrenom(),
                utilisateur.getNom());
    }
}
