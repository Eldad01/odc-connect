package com.odc.backend.controleur;

import java.net.URI;
import java.security.Principal;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.odc.backend.dto.OffreModificationPartielleRequete;
import com.odc.backend.dto.OffreReponse;
import com.odc.backend.dto.OffreRequete;
import com.odc.backend.dto.OffreResumeReponse;
import com.odc.backend.entite.StatutOffre;
import com.odc.backend.service.ServiceOffre;

import jakarta.validation.Valid;

/**
 * Endpoints /offres (US 02 à US 06). Lecture : tout utilisateur connecté ;
 * écriture : ADMIN.
 */
@RestController
@RequestMapping("/offres")
public class ControleurOffre {

    private final ServiceOffre serviceOffre;

    public ControleurOffre(ServiceOffre serviceOffre) {
        this.serviceOffre = serviceOffre;
    }

    /** Liste paginée, filtrable par formation, mot-clé, statut (ADMIN) et mes formations. */
    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public Page<OffreResumeReponse> lister(Principal principal,
            @RequestParam(required = false) Long formation,
            @RequestParam(required = false) String motCle,
            @RequestParam(required = false) StatutOffre statut,
            @RequestParam(defaultValue = "false") boolean mesFormations,
            Pageable pageable) {
        return serviceOffre.lister(principal, formation, motCle, statut, mesFormations, pageable);
    }

    /** Détail complet d'une offre, avec incrément du compteur de consultations. */
    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public OffreReponse consulter(@PathVariable Long id) {
        return serviceOffre.consulter(id);
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<OffreReponse> creer(Principal principal, @Valid @RequestBody OffreRequete requete) {
        OffreReponse creee = serviceOffre.creer(principal, requete);
        return ResponseEntity.created(URI.create("/offres/" + creee.id())).body(creee);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public OffreReponse remplacer(Principal principal, @PathVariable Long id,
            @Valid @RequestBody OffreRequete requete) {
        return serviceOffre.remplacer(principal, id, requete);
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public OffreReponse modifierPartiellement(Principal principal, @PathVariable Long id,
            @Valid @RequestBody OffreModificationPartielleRequete requete) {
        return serviceOffre.modifierPartiellement(principal, id, requete);
    }

    @PatchMapping("/{id}/cloture")
    @PreAuthorize("hasRole('ADMIN')")
    public OffreReponse cloturer(Principal principal, @PathVariable Long id) {
        return serviceOffre.cloturer(principal, id);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> supprimer(Principal principal, @PathVariable Long id) {
        serviceOffre.supprimer(principal, id);
        return ResponseEntity.noContent().build();
    }
}
