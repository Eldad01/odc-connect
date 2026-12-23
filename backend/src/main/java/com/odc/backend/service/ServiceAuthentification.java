package com.odc.backend.service;

import java.security.Principal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
    public record SessionOuverte(JetonAccesReponse acces, String jetonRenouvellement) {
    }

    private final UtilisateurDepot utilisateurDepot;
    private final PasswordEncoder encodeurMotDePasse;
    private final ServiceJeton serviceJeton;
    private final ServiceJetonAcces serviceJetonAcces;
    private final ServiceUtilisateurConnecte serviceUtilisateurConnecte;
    private final Clock horloge;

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
            Clock horloge) {
        this.utilisateurDepot = utilisateurDepot;
        this.encodeurMotDePasse = encodeurMotDePasse;
        this.serviceJeton = serviceJeton;
        this.serviceJetonAcces = serviceJetonAcces;
        this.serviceUtilisateurConnecte = serviceUtilisateurConnecte;
        this.horloge = horloge;
        this.empreinteFactice = encodeurMotDePasse.encode("mot-de-passe-factice-odc");
    }

    /**
     * Vérifie l'adresse et le mot de passe (BCrypt). Même message d'erreur si
     * l'adresse est inconnue ou si le mot de passe est faux. Seul un compte ACTIF
     * peut se connecter. Un compte bloqué est refusé avant de regarder le mot de
     * passe : la réponse ne dit pas s'il était juste.
     * noRollbackFor : l'échec compté doit rester enregistré malgré l'erreur renvoyée.
     */
    @Transactional(noRollbackFor = { ConnexionRefuseeException.class, CompteBloqueException.class })
    public SessionOuverte connecter(ConnexionRequete requete) {
        Utilisateur utilisateur = utilisateurDepot.findByEmailIgnoreCase(requete.email().trim()).orElse(null);
        LocalDateTime maintenant = LocalDateTime.now(horloge);

        if (utilisateur != null && estBloque(utilisateur, maintenant)) {
            throw new CompteBloqueException(MESSAGE_COMPTE_BLOQUE);
        }
        if (!motDePasseCorrect(utilisateur, requete.motDePasse())) {
            if (utilisateur != null) {
                enregistrerEchec(utilisateur, maintenant);
            }
            throw new ConnexionRefuseeException(MESSAGE_IDENTIFIANTS);
        }
        if (utilisateur.getStatut() != StatutCompte.ACTIF) {
            throw new AccesRefuseException(MESSAGE_COMPTE_INACTIF);
        }

        // Connexion réussie : le compteur et la date du premier échec repartent de zéro
        utilisateur.setNombreEchecs(0);
        utilisateur.setDatePremierEchec(null);
        utilisateur.setBloqueJusqua(null);
        journal.info("Connexion réussie : utilisateur id {}", utilisateur.getId());
        return ouvrirSession(utilisateur);
    }

    /**
     * Échange le jeton de renouvellement du cookie contre un nouveau jeton
     * d'accès et un nouveau jeton de renouvellement (l'ancien ne sert plus).
     */
    @Transactional
    public SessionOuverte renouveler(String jetonRenouvellement) {
        if (jetonRenouvellement == null || jetonRenouvellement.isBlank()) {
            throw new ConnexionRefuseeException(MESSAGE_SESSION);
        }
        Utilisateur utilisateur;
        try {
            utilisateur = serviceJeton.consommerJeton(jetonRenouvellement, TypeJeton.RAFRAICHISSEMENT);
        } catch (RequeteInvalideException | LienExpireException e) {
            throw new ConnexionRefuseeException(MESSAGE_SESSION);
        }
        if (utilisateur.getStatut() != StatutCompte.ACTIF) {
            throw new ConnexionRefuseeException(MESSAGE_SESSION);
        }
        return ouvrirSession(utilisateur);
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
     */
    private void enregistrerEchec(Utilisateur utilisateur, LocalDateTime maintenant) {
        LocalDateTime premierEchec = utilisateur.getDatePremierEchec();
        boolean nouvelleSerie = premierEchec == null || utilisateur.getNombreEchecs() == 0
                || maintenant.isAfter(premierEchec.plus(FENETRE_ECHECS));
        if (nouvelleSerie) {
            utilisateur.setNombreEchecs(1);
            utilisateur.setDatePremierEchec(maintenant);
            return;
        }

        int echecs = utilisateur.getNombreEchecs() + 1;
        if (echecs < ECHECS_AVANT_BLOCAGE) {
            utilisateur.setNombreEchecs(echecs);
            return;
        }
        utilisateur.setNombreEchecs(0);
        utilisateur.setDatePremierEchec(null);
        utilisateur.setBloqueJusqua(maintenant.plus(DUREE_BLOCAGE));
        journal.warn("Compte bloqué {} minutes après {} échecs de connexion : utilisateur id {}",
                DUREE_BLOCAGE.toMinutes(), ECHECS_AVANT_BLOCAGE, utilisateur.getId());
        throw new CompteBloqueException(MESSAGE_COMPTE_BLOQUE);
    }

    private boolean motDePasseCorrect(Utilisateur utilisateur, String motDePasse) {
        boolean aUnMotDePasse = utilisateur != null && utilisateur.getMotDePasse() != null;
        String empreinte = aUnMotDePasse ? utilisateur.getMotDePasse() : empreinteFactice;
        boolean correspond = encodeurMotDePasse.matches(motDePasse, empreinte);
        return aUnMotDePasse && correspond;
    }

    private SessionOuverte ouvrirSession(Utilisateur utilisateur) {
        JetonAccesReponse acces = new JetonAccesReponse(
                serviceJetonAcces.creer(utilisateur),
                "Bearer",
                ServiceJetonAcces.DUREE.toSeconds(),
                utilisateur.getRole(),
                utilisateur.getPrenom(),
                utilisateur.getNom());
        String renouvellement = serviceJeton.creerJeton(utilisateur, TypeJeton.RAFRAICHISSEMENT);
        return new SessionOuverte(acces, renouvellement);
    }
}
