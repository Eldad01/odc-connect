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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.odc.backend.dto.CommentaireReponse;
import com.odc.backend.dto.CommentaireRequete;
import com.odc.backend.dto.ReactionReponse;
import com.odc.backend.entite.TriCommentaires;
import com.odc.backend.service.ServiceCommentaires;
import com.odc.backend.service.ServiceUtilisateurConnecte;

import jakarta.validation.Valid;

/** Commentaires des publications, pour tout utilisateur connecté qui voit la publication. */
@RestController
public class ControleurCommentaires {

    private final ServiceCommentaires serviceCommentaires;
    private final ServiceUtilisateurConnecte utilisateurConnecte;

    public ControleurCommentaires(ServiceCommentaires serviceCommentaires,
            ServiceUtilisateurConnecte utilisateurConnecte) {
        this.serviceCommentaires = serviceCommentaires;
        this.utilisateurConnecte = utilisateurConnecte;
    }

    /**
     * Commentaires principaux avec leurs 3 dernières réponses ; tri RECENTS (par
     * défaut), ANCIENS ou POPULAIRES (le plus de « j'aime » d'abord).
     */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/publications/{id}/commentaires")
    public Page<CommentaireReponse> lister(Principal principal, @PathVariable Long id,
            @RequestParam(required = false) TriCommentaires tri,
            @PageableDefault(size = 20) Pageable pageable) {
        return serviceCommentaires.lister(utilisateurConnecte.actif(principal), id,
                tri == null ? TriCommentaires.RECENTS : tri, pageable);
    }

    @PreAuthorize("isAuthenticated()")
    @PostMapping("/publications/{id}/commentaires")
    public ResponseEntity<CommentaireReponse> ajouter(Principal principal, @PathVariable Long id,
            @Valid @RequestBody CommentaireRequete requete) {
        CommentaireReponse commentaire = serviceCommentaires.ajouter(utilisateurConnecte.actif(principal), id,
                requete);
        return ResponseEntity.created(URI.create("/commentaires/" + commentaire.id())).body(commentaire);
    }

    /** Toutes les réponses d'un commentaire (« voir plus »), paginées. */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/commentaires/{id}/reponses")
    public Page<CommentaireReponse> reponses(Principal principal, @PathVariable Long id,
            @PageableDefault(size = 20) Pageable pageable) {
        return serviceCommentaires.reponses(utilisateurConnecte.actif(principal), id, pageable);
    }

    @PreAuthorize("isAuthenticated()")
    @DeleteMapping("/commentaires/{id}")
    public ResponseEntity<Void> supprimer(Principal principal, @PathVariable Long id) {
        serviceCommentaires.supprimer(utilisateurConnecte.actif(principal), id);
        return ResponseEntity.noContent().build();
    }

    @PreAuthorize("isAuthenticated()")
    @PutMapping("/commentaires/{id}/reaction")
    public ReactionReponse aimer(Principal principal, @PathVariable Long id) {
        return serviceCommentaires.aimer(utilisateurConnecte.actif(principal), id);
    }

    @PreAuthorize("isAuthenticated()")
    @DeleteMapping("/commentaires/{id}/reaction")
    public ReactionReponse nePlusAimer(Principal principal, @PathVariable Long id) {
        return serviceCommentaires.nePlusAimer(utilisateurConnecte.actif(principal), id);
    }
}
