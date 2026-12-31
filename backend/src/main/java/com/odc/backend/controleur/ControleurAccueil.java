package com.odc.backend.controleur;

import java.security.Principal;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RestController;

import com.odc.backend.dto.ChecklistReponse;
import com.odc.backend.dto.PresenceReponse;
import com.odc.backend.service.ServiceAccueil;
import com.odc.backend.service.ServiceUtilisateurConnecte;

/**
 * Accueil, pour tout utilisateur connecté (administrateurs compris) :
 * GET /accueil/checklist, PUT /accueil/carte-visitee et GET /communaute/presence.
 */
@RestController
public class ControleurAccueil {

    private final ServiceAccueil serviceAccueil;
    private final ServiceUtilisateurConnecte utilisateurConnecte;

    public ControleurAccueil(ServiceAccueil serviceAccueil, ServiceUtilisateurConnecte utilisateurConnecte) {
        this.serviceAccueil = serviceAccueil;
        this.utilisateurConnecte = utilisateurConnecte;
    }

    @PreAuthorize("isAuthenticated()")
    @GetMapping("/accueil/checklist")
    public ChecklistReponse checklist(Principal principal) {
        return serviceAccueil.checklist(utilisateurConnecte.actif(principal));
    }

    /** Le frontend l'appelle en ouvrant la carte des membres ; 204. */
    @PreAuthorize("isAuthenticated()")
    @PutMapping("/accueil/carte-visitee")
    public ResponseEntity<Void> carteVisitee(Principal principal) {
        serviceAccueil.carteVisitee(utilisateurConnecte.actif(principal));
        return ResponseEntity.noContent().build();
    }

    @PreAuthorize("isAuthenticated()")
    @GetMapping("/communaute/presence")
    public PresenceReponse presence(Principal principal) {
        return serviceAccueil.presence(utilisateurConnecte.actif(principal));
    }
}
