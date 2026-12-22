package com.odc.backend.service;

import java.security.Principal;

import org.springframework.stereotype.Service;

import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.AccesRefuseException;
import com.odc.backend.exception.RessourceIntrouvableException;

/**
 * Retrouve l'utilisateur connecté à partir du Principal (son adresse e-mail),
 * en attendant la sécurité d'Isabel. Sert aux vérifications des formations
 * déclarées (US 10) : accès ADMIN, et téléchargement d'attestation réservé au
 * propriétaire ou à un administrateur (RG 15).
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
     * Retrouve l'utilisateur connecté, quel que soit son rôle : 404 s'il est
     * absent ou inconnu.
     */
    public Utilisateur utilisateur(Principal principal) {
        return charger(principal, "Utilisateur connecté introuvable.");
    }

    private Utilisateur charger(Principal principal, String messageIntrouvable) {
        if (principal == null || principal.getName() == null || principal.getName().isBlank()) {
            throw new RessourceIntrouvableException(messageIntrouvable);
        }
        return utilisateurDepot.findByEmailIgnoreCase(principal.getName())
                .orElseThrow(() -> new RessourceIntrouvableException(messageIntrouvable));
    }
}
