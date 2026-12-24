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

import com.odc.backend.dto.DemandeContactReponse;
import com.odc.backend.dto.DemandeContactRequete;
import com.odc.backend.dto.ReponseDemandeRequete;
import com.odc.backend.service.ServiceDemandesContact;
import com.odc.backend.service.ServiceUtilisateurConnecte;

import jakarta.validation.Valid;

/**
 * Demandes de contact entre participants : POST et GET /messagerie/demandes,
 * PATCH /messagerie/demandes/{id}. Réservé au rôle PARTICIPANT.
 */
@RestController
@RequestMapping("/messagerie/demandes")
public class ControleurDemandesContact {

    private final ServiceDemandesContact serviceDemandes;
    private final ServiceUtilisateurConnecte utilisateurConnecte;

    public ControleurDemandesContact(ServiceDemandesContact serviceDemandes,
            ServiceUtilisateurConnecte utilisateurConnecte) {
        this.serviceDemandes = serviceDemandes;
        this.utilisateurConnecte = utilisateurConnecte;
    }

    /** Envoie une demande de contact ; 201. */
    @PreAuthorize("hasRole('PARTICIPANT')")
    @PostMapping
    public ResponseEntity<DemandeContactReponse> envoyer(Principal principal,
            @Valid @RequestBody DemandeContactRequete requete) {
        DemandeContactReponse demande = serviceDemandes.envoyer(utilisateurConnecte.participantActif(principal),
                requete.destinataireId());
        return ResponseEntity.created(URI.create("/messagerie/demandes/" + demande.id())).body(demande);
    }

    /** Demandes reçues (sens=recues, par défaut) ou envoyées (sens=envoyees), en attente d'abord. */
    @PreAuthorize("hasRole('PARTICIPANT')")
    @GetMapping
    public Page<DemandeContactReponse> lister(Principal principal,
            @RequestParam(defaultValue = "recues") String sens,
            @PageableDefault(size = 20) Pageable pageable) {
        return serviceDemandes.lister(utilisateurConnecte.participantActif(principal), sens, pageable);
    }

    /** Le destinataire accepte ou refuse une demande en attente. */
    @PreAuthorize("hasRole('PARTICIPANT')")
    @PatchMapping("/{id}")
    public DemandeContactReponse repondre(Principal principal, @PathVariable Long id,
            @Valid @RequestBody ReponseDemandeRequete requete) {
        return serviceDemandes.repondre(utilisateurConnecte.participantActif(principal), id, requete.decision());
    }
}
