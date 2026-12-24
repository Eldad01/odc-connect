package com.odc.backend.controleur;

import java.net.URI;
import java.security.Principal;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.odc.backend.dto.SignalementReponse;
import com.odc.backend.dto.SignalementRequete;
import com.odc.backend.dto.TraitementSignalementRequete;
import com.odc.backend.entite.StatutSignalement;
import com.odc.backend.service.ServiceSignalements;
import com.odc.backend.service.ServiceUtilisateurConnecte;

import jakarta.validation.Valid;

/**
 * Signalements : POST /signalements pour tout utilisateur connecté,
 * GET /signalements et PATCH /signalements/{id} pour l'ADMIN.
 */
@RestController
@RequestMapping("/signalements")
public class ControleurSignalements {

    private final ServiceSignalements serviceSignalements;
    private final ServiceUtilisateurConnecte utilisateurConnecte;

    public ControleurSignalements(ServiceSignalements serviceSignalements,
            ServiceUtilisateurConnecte utilisateurConnecte) {
        this.serviceSignalements = serviceSignalements;
        this.utilisateurConnecte = utilisateurConnecte;
    }

    /** Signale un message ou un membre ; 201. */
    @PreAuthorize("isAuthenticated()")
    @PostMapping
    public ResponseEntity<SignalementReponse> signaler(Principal principal,
            @Valid @RequestBody SignalementRequete requete) {
        SignalementReponse signalement = serviceSignalements.signaler(utilisateurConnecte.actif(principal),
                requete.messageId(), requete.membreId(), requete.motif());
        return ResponseEntity.created(URI.create("/signalements/" + signalement.id())).body(signalement);
    }

    /** Signalements, paginés ; statut=OUVERT ou TRAITE pour filtrer. */
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping
    public Page<SignalementReponse> lister(Principal principal,
            @RequestParam(required = false) StatutSignalement statut,
            @PageableDefault(size = 20) Pageable pageable) {
        utilisateurConnecte.administrateurActif(principal);
        return serviceSignalements.lister(statut, pageable);
    }

    /** Traite un signalement et, si demandé, supprime le message signalé. */
    @PreAuthorize("hasRole('ADMIN')")
    @PatchMapping("/{id}")
    public SignalementReponse traiter(Principal principal, @PathVariable Long id,
            @RequestBody(required = false) TraitementSignalementRequete requete) {
        boolean supprimerMessage = requete != null && Boolean.TRUE.equals(requete.supprimerMessage());
        return serviceSignalements.traiter(utilisateurConnecte.administrateurActif(principal), id, supprimerMessage);
    }
}
