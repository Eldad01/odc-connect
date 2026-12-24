package com.odc.backend.controleur;

import java.net.URI;
import java.security.Principal;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import com.odc.backend.dto.CandidatureReponse;
import com.odc.backend.service.ServiceCandidature;
import com.odc.backend.service.ServiceUtilisateurConnecte;

/**
 * Suivi des candidatures du participant connecté (US 11, RG 16 : une seule par
 * offre).
 * GET /moi/candidatures, POST et DELETE /moi/candidatures/{offreId}.
 */
@RestController
public class ControleurCandidatures {

    private final ServiceCandidature serviceCandidature;
    private final ServiceUtilisateurConnecte utilisateurConnecte;

    public ControleurCandidatures(ServiceCandidature serviceCandidature,
            ServiceUtilisateurConnecte utilisateurConnecte) {
        this.serviceCandidature = serviceCandidature;
        this.utilisateurConnecte = utilisateurConnecte;
    }

    /**
     * « Mes candidatures », la plus récente d'abord, avec le statut actuel de
     * chaque offre.
     */
    @PreAuthorize("hasRole('PARTICIPANT')")
    @GetMapping("/moi/candidatures")
    public Page<CandidatureReponse> lister(Principal principal,
            @PageableDefault(size = 20) Pageable pageable) {
        Long participantId = utilisateurConnecte.participant(principal).getId();
        return serviceCandidature.lister(participantId, pageable);
    }

    /**
     * Bouton « J'ai candidaté » : 201, ou 409 si une candidature existe déjà pour
     * cette offre.
     */
    @PreAuthorize("hasRole('PARTICIPANT')")
    @PostMapping("/moi/candidatures/{offreId}")
    public ResponseEntity<CandidatureReponse> declarer(Principal principal, @PathVariable Long offreId) {
        Long participantId = utilisateurConnecte.participant(principal).getId();
        CandidatureReponse candidature = serviceCandidature.declarer(participantId, offreId);
        return ResponseEntity.created(URI.create("/moi/candidatures/" + offreId)).body(candidature);
    }

    /** Annule la candidature notée : 204, même si elle n'existait pas. */
    @PreAuthorize("hasRole('PARTICIPANT')")
    @DeleteMapping("/moi/candidatures/{offreId}")
    public ResponseEntity<Void> annuler(Principal principal, @PathVariable Long offreId) {
        Long participantId = utilisateurConnecte.participant(principal).getId();
        serviceCandidature.annuler(participantId, offreId);
        return ResponseEntity.noContent().build();
    }
}