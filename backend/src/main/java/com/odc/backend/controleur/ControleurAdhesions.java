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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.odc.backend.dto.DecisionAdhesionRequete;
import com.odc.backend.dto.DemandeAdhesionReponse;
import com.odc.backend.dto.DemandeAdhesionRequete;
import com.odc.backend.dto.GroupeARejoindreReponse;
import com.odc.backend.entite.StatutDemande;
import com.odc.backend.service.ServiceAdhesions;
import com.odc.backend.service.ServiceUtilisateurConnecte;

import jakarta.validation.Valid;

/**
 * Demandes d'adhésion : groupes à rejoindre et demande pour un participant
 * ACTIF ; liste et traitement pour l'ADMIN.
 */
@RestController
public class ControleurAdhesions {

    private final ServiceAdhesions serviceAdhesions;
    private final ServiceUtilisateurConnecte utilisateurConnecte;

    public ControleurAdhesions(ServiceAdhesions serviceAdhesions, ServiceUtilisateurConnecte utilisateurConnecte) {
        this.serviceAdhesions = serviceAdhesions;
        this.utilisateurConnecte = utilisateurConnecte;
    }

    /** Groupes dont je ne suis pas membre ; formation=… pour filtrer. */
    @PreAuthorize("hasRole('PARTICIPANT')")
    @GetMapping("/groupes/a-rejoindre")
    public Page<GroupeARejoindreReponse> aRejoindre(Principal principal,
            @RequestParam(required = false) Long formation, @PageableDefault(size = 20) Pageable pageable) {
        return serviceAdhesions.aRejoindre(utilisateurConnecte.participantActif(principal), formation, pageable);
    }

    /** Demande à rejoindre un groupe ; 201. */
    @PreAuthorize("hasRole('PARTICIPANT')")
    @PostMapping("/groupes/{id}/demandes")
    public ResponseEntity<DemandeAdhesionReponse> demander(Principal principal, @PathVariable Long id,
            @Valid @RequestBody(required = false) DemandeAdhesionRequete requete) {
        DemandeAdhesionReponse demande = serviceAdhesions.demander(utilisateurConnecte.participantActif(principal),
                id, requete == null ? null : requete.message());
        return ResponseEntity.created(URI.create("/demandes-adhesion/" + demande.id())).body(demande);
    }

    /** ADMIN : demandes, paginées ; statut=EN_ATTENTE, ACCEPTEE ou REFUSEE pour filtrer. */
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/demandes-adhesion")
    public Page<DemandeAdhesionReponse> lister(Principal principal,
            @RequestParam(required = false) StatutDemande statut, @PageableDefault(size = 20) Pageable pageable) {
        utilisateurConnecte.administrateurActif(principal);
        return serviceAdhesions.lister(statut, pageable);
    }

    /** ADMIN : accepte ou refuse une demande. */
    @PreAuthorize("hasRole('ADMIN')")
    @PatchMapping("/demandes-adhesion/{id}")
    public DemandeAdhesionReponse traiter(Principal principal, @PathVariable Long id,
            @Valid @RequestBody DecisionAdhesionRequete requete) {
        return serviceAdhesions.traiter(utilisateurConnecte.administrateurActif(principal), id, requete.decision(),
                requete.motif());
    }
}
