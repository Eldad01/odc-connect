package com.odc.backend.controleur;

import java.security.Principal;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.odc.backend.dto.CoordonneesRequete;
import com.odc.backend.dto.PartagePositionReponse;
import com.odc.backend.dto.PartagePositionRequete;
import com.odc.backend.dto.PositionMembreReponse;
import com.odc.backend.service.ServicePositions;
import com.odc.backend.service.ServiceUtilisateurConnecte;

import jakarta.validation.Valid;

/** Partage de position (carte des membres), pour tout utilisateur connecté. */
@RestController
@RequestMapping("/positions")
public class ControleurPositions {

    private final ServicePositions servicePositions;
    private final ServiceUtilisateurConnecte utilisateurConnecte;

    public ControleurPositions(ServicePositions servicePositions, ServiceUtilisateurConnecte utilisateurConnecte) {
        this.servicePositions = servicePositions;
        this.utilisateurConnecte = utilisateurConnecte;
    }

    /** Positions que l'utilisateur connecté a le droit de voir. */
    @PreAuthorize("isAuthenticated()")
    @GetMapping
    public Page<PositionMembreReponse> visibles(Principal principal, @PageableDefault(size = 20) Pageable pageable) {
        return servicePositions.visibles(utilisateurConnecte.actif(principal), pageable);
    }

    /** Mon partage actuel, ou le mode fantôme. */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/moi")
    public PartagePositionReponse lire(Principal principal) {
        return servicePositions.lire(utilisateurConnecte.actif(principal));
    }

    /** Active ou modifie le partage. */
    @PreAuthorize("isAuthenticated()")
    @PutMapping("/moi")
    public PartagePositionReponse regler(Principal principal, @Valid @RequestBody PartagePositionRequete requete) {
        return servicePositions.regler(utilisateurConnecte.actif(principal), requete);
    }

    /** Met à jour la dernière position. */
    @PreAuthorize("isAuthenticated()")
    @PostMapping("/moi/coordonnees")
    public PartagePositionReponse placer(Principal principal, @Valid @RequestBody CoordonneesRequete requete) {
        return servicePositions.placer(utilisateurConnecte.actif(principal), requete.latitude(),
                requete.longitude(), requete.precisionMetres());
    }

    /** Arrête le partage et efface la position ; 204. */
    @PreAuthorize("isAuthenticated()")
    @DeleteMapping("/moi")
    public ResponseEntity<Void> arreter(Principal principal) {
        servicePositions.arreter(utilisateurConnecte.actif(principal));
        return ResponseEntity.noContent().build();
    }
}
