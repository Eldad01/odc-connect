package com.odc.backend.controleur;

import java.net.URI;
import java.security.Principal;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.odc.backend.dto.OffreModificationPartielleRequete;
import com.odc.backend.dto.OffreReponse;
import com.odc.backend.dto.OffreRequete;
import com.odc.backend.service.ServiceOffre;

import jakarta.validation.Valid;

/** Endpoints de publication et de gestion des offres (US 04). */
@RestController
@RequestMapping("/offres")
public class ControleurOffre {

    private final ServiceOffre serviceOffre;

    public ControleurOffre(ServiceOffre serviceOffre) {
        this.serviceOffre = serviceOffre;
    }

    @PostMapping
    public ResponseEntity<OffreReponse> creer(@Valid @RequestBody OffreRequete requete, Principal principal) {
        OffreReponse creee = serviceOffre.creer(requete, principal);
        return ResponseEntity.created(URI.create("/offres/" + creee.id())).body(creee);
    }

    @PutMapping("/{id}")
    public OffreReponse remplacer(@PathVariable Long id, @Valid @RequestBody OffreRequete requete) {
        return serviceOffre.remplacer(id, requete);
    }

    @PatchMapping("/{id}")
    public OffreReponse modifierPartiellement(@PathVariable Long id,
            @Valid @RequestBody OffreModificationPartielleRequete requete) {
        return serviceOffre.modifierPartiellement(id, requete);
    }

    @PatchMapping("/{id}/cloture")
    public OffreReponse cloturer(@PathVariable Long id) {
        return serviceOffre.cloturer(id);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> supprimer(@PathVariable Long id) {
        serviceOffre.supprimer(id);
        return ResponseEntity.noContent().build();
    }
}
