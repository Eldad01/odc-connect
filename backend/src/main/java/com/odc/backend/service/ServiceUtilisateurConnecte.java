package com.odc.backend.service;

import java.security.Principal;

import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;

import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.AccesRefuseException;
import com.odc.backend.exception.RessourceIntrouvableException;

/**
 * Retrouve l'utilisateur connecté à partir du Principal (son adresse e-mail),
 * en attendant la sécurité d'Isabel. Sert aux vérifications des formations
 * déclarées (US 10) et à l'espace du participant (/moi/**) : notifications,
 * favoris et candidatures.
 */
@Service
public class ServiceUtilisateurConnecte {

    private final UtilisateurDepot utilisateurDepot;

    public ServiceUtilisateurConnecte(UtilisateurDepot utilisateurDepot) {
        this.utilisateurDepot = utilisateurDepot;
    }

    /**
     * Exige un administrateur connecté : 404 s'il est absent ou inconnu, 403 si
     * le compte connecté n'a pas le rôle ADMIN.
     */
    public Utilisateur administrateur(Principal principal) {
        Utilisateur utilisateur = charger(principal, "Administrateur connecté introuvable.");
        if (utilisateur.getRole() != Role.ADMIN) {
            throw new AccesRefuseException(
                    "Accès refusé : cette action est réservée à un administrateur.");
        }
        return utilisateur;
    }

    /**
     * Exige un participant connecté : 404 s'il est absent ou inconnu, 403 si
     * le compte connecté n'a pas le rôle PARTICIPANT.
     */
    public Utilisateur participant(Principal principal) {
        Utilisateur utilisateur = charger(principal, "Participant connecté introuvable.");
        if (utilisateur.getRole() != Role.PARTICIPANT) {
            throw new AccesRefuseException(
                    "Accès refusé : cette action est réservée à un participant.");
        }
        return utilisateur;
    }

    /**
     * Retrouve l'utilisateur connecté, quel que soit son rôle : 404 s'il est
     * absent ou inconnu.
     */
    public Utilisateur utilisateur(Principal principal) {
        return charger(principal, "Utilisateur connecté introuvable.");
    }

    /**
     * Exige un compte connecté ACTIF, quel que soit son rôle (messagerie,
     * annuaire, positions, notifications) : 404 s'il est absent ou inconnu,
     * 403 si le compte n'est pas actif.
     */
    public Utilisateur actif(Principal principal) {
        return exigerActif(charger(principal, "Utilisateur connecté introuvable."));
    }

    /** Exige un administrateur connecté dont le compte est ACTIF (modération, signalements). */
    public Utilisateur administrateurActif(Principal principal) {
        return exigerActif(administrateur(principal));
    }

    /** Exige un participant connecté dont le compte est ACTIF (demandes de contact). */
    public Utilisateur participantActif(Principal principal) {
        return exigerActif(participant(principal));
    }

    /**
     * Identifiant du compte lu dans le claim « id » du jeton, sans requête à la
     * base ; null si le Principal n'est pas un jeton JWT ou n'a pas ce claim.
     */
    public static Long identifiantDuJeton(Principal principal) {
        if (principal instanceof JwtAuthenticationToken jeton) {
            Object id = jeton.getToken().getClaims().get("id");
            if (id instanceof Number nombre) {
                return nombre.longValue();
            }
            if (id instanceof String texte && texte.matches("\\d{1,18}")) {
                return Long.valueOf(texte);
            }
        }
        return null;
    }

    private static Utilisateur exigerActif(Utilisateur utilisateur) {
        if (utilisateur.getStatut() != StatutCompte.ACTIF) {
            throw new AccesRefuseException("Accès refusé : votre compte n'est pas actif.");
        }
        return utilisateur;
    }

    private Utilisateur charger(Principal principal, String messageIntrouvable) {
        if (principal == null || principal.getName() == null || principal.getName().isBlank()) {
            throw new RessourceIntrouvableException(messageIntrouvable);
        }
        return utilisateurDepot.findByEmailIgnoreCase(principal.getName())
                .orElseThrow(() -> new RessourceIntrouvableException(messageIntrouvable));
    }
}