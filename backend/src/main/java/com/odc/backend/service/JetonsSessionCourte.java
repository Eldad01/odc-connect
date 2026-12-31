package com.odc.backend.service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.odc.backend.depot.JetonDepot;
import com.odc.backend.entite.Jeton;
import com.odc.backend.entite.TypeJeton;
import com.odc.backend.entite.Utilisateur;

/**
 * Jetons de renouvellement d'une session courte (« Se souvenir de moi » décoché).
 * <ul>
 * <li>Même table et même type (RAFRAICHISSEMENT) que les jetons de 7 jours : ils
 * sont consommés, invalidés à la déconnexion et effacés de la même façon.</li>
 * <li>Leur valeur commence par « s. » : on reconnaît ainsi une session courte au
 * renouvellement. Le préfixe fait partie de l'empreinte SHA-256 enregistrée : le
 * retirer ou l'ajouter donne un jeton inconnu.</li>
 * <li>Leur date de fin est fixée à l'ouverture de la session (12 heures) et reprise
 * telle quelle à chaque renouvellement : une session courte ne s'allonge jamais.</li>
 * </ul>
 * Le contrat partagé ServiceJeton n'est pas modifié.
 */
@Component
public class JetonsSessionCourte {

    /** Durée d'une session courte, depuis la connexion. */
    public static final Duration DUREE = Duration.ofHours(12);

    static final String PREFIXE = "s.";

    private static final int TAILLE_OCTETS = 32;

    private final JetonDepot jetonDepot;
    private final Clock horloge;
    private final SecureRandom aleatoire = new SecureRandom();

    public JetonsSessionCourte(JetonDepot jetonDepot, Clock horloge) {
        this.jetonDepot = jetonDepot;
        this.horloge = horloge;
    }

    /** Fin d'une nouvelle session courte : maintenant + 12 heures. */
    public LocalDateTime finNouvelleSession() {
        return LocalDateTime.now(horloge).plus(DUREE);
    }

    /** Crée un jeton de session courte valable jusqu'à la date donnée (appelée dans une transaction). */
    public String creer(Utilisateur utilisateur, LocalDateTime fin) {
        byte[] octets = new byte[TAILLE_OCTETS];
        aleatoire.nextBytes(octets);
        String valeur = PREFIXE + Base64.getUrlEncoder().withoutPadding().encodeToString(octets);
        jetonDepot.save(new Jeton(utilisateur, TypeJeton.RAFRAICHISSEMENT, ServiceJetonReel.empreinte(valeur), fin));
        return valeur;
    }

    /** Vrai si la valeur est celle d'un jeton de session courte. */
    public static boolean estCourte(String valeur) {
        return valeur != null && valeur.startsWith(PREFIXE);
    }

    /** Date de fin enregistrée pour ce jeton, s'il existe (lue avant de le consommer). */
    public Optional<LocalDateTime> fin(String valeur) {
        return jetonDepot.findByValeurHachee(ServiceJetonReel.empreinte(valeur)).map(Jeton::getDateExpiration);
    }
}
