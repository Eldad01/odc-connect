package com.odc.backend.controleur;

import java.net.URI;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.odc.backend.dto.CategoriePublicationReponse;
import com.odc.backend.dto.CategoriePublicationRequete;
import com.odc.backend.service.ServiceCategoriesPublication;

import jakarta.validation.Valid;

/** Catégories des publications : liste pour tout utilisateur connecté, gestion par l'administrateur. */
@RestController
@RequestMapping("/publications/categories")
public class ControleurCategoriesPublication {

    private final ServiceCategoriesPublication serviceCategories;

    public ControleurCategoriesPublication(ServiceCategoriesPublication serviceCategories) {
        this.serviceCategories = serviceCategories;
    }

    @PreAuthorize("isAuthenticated()")
    @GetMapping
    public List<CategoriePublicationReponse> lister() {
        return serviceCategories.lister();
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping
    public ResponseEntity<CategoriePublicationReponse> creer(@Valid @RequestBody CategoriePublicationRequete requete) {
        CategoriePublicationReponse creee = serviceCategories.creer(requete);
        return ResponseEntity.created(URI.create("/publications/categories/" + creee.id())).body(creee);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping("/{id}")
    public CategoriePublicationReponse modifier(@PathVariable Long id,
            @Valid @RequestBody CategoriePublicationRequete requete) {
        return serviceCategories.modifier(id, requete);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> supprimer(@PathVariable Long id) {
        serviceCategories.supprimer(id);
        return ResponseEntity.noContent().build();
    }
}
