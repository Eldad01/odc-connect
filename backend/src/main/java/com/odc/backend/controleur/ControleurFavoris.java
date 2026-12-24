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

import com.odc.backend.dto.FavoriReponse;
import com.odc.backend.service.ServiceFavori;
import com.odc.backend.service.ServiceUtilisateurConnecte;

/**
 * Favoris du participant connecté (US 08, RG 11 : visibles par leur
 * propriétaire seulement).
 * GET /moi/favoris, POST et DELETE /moi/favoris/{offreId}.
 */
@RestController
public class ControleurFavoris {

    private final ServiceFavori serviceFavori;
    private final ServiceUtilisateurConnecte utilisateurConnecte;

    public ControleurFavoris(ServiceFavori serviceFavori, ServiceUtilisateurConnecte utilisateurConnecte) {
        this.serviceFavori = serviceFavori;
        this.utilisateurConnecte = utilisateurConnecte;
    }

    /**
     * « Mes favoris », le plus récent d'abord ; une offre clôturée ou expirée reste
     * avec son statut.
     */
    @PreAuthorize("hasRole('PARTICIPANT')")
    @GetMapping("/moi/favoris")
    public Page<FavoriReponse> lister(Principal principal,
            @PageableDefault(size = 20) Pageable pageable) {
        Long participantId = utilisateurConnecte.participant(principal).getId();
        return serviceFavori.lister(participantId, pageable);
    }

    /** Ajout en un clic : 201, ou 409 si l'offre est déjà dans les favoris. */
    @PreAuthorize("hasRole('PARTICIPANT')")
    @PostMapping("/moi/favoris/{offreId}")
    public ResponseEntity<FavoriReponse> ajouter(Principal principal, @PathVariable Long offreId) {
        Long participantId = utilisateurConnecte.participant(principal).getId();
        FavoriReponse favori = serviceFavori.ajouter(participantId, offreId);
        return ResponseEntity.created(URI.create("/moi/favoris/" + offreId)).body(favori);
    }

    /** Retire l'offre des favoris : 204, même si elle n'y était pas. */
    @PreAuthorize("hasRole('PARTICIPANT')")
    @DeleteMapping("/moi/favoris/{offreId}")
    public ResponseEntity<Void> retirer(Principal principal, @PathVariable Long offreId) {
        Long participantId = utilisateurConnecte.participant(principal).getId();
        serviceFavori.retirer(participantId, offreId);
        return ResponseEntity.noContent().build();
    }
}