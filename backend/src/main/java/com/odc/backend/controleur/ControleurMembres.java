package com.odc.backend.controleur;

import java.security.Principal;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.odc.backend.dto.MembreDetailReponse;
import com.odc.backend.dto.MembreReponse;
import com.odc.backend.dto.CompteursMembresReponse;
import com.odc.backend.entite.CategorieMembre;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.TriMembres;
import com.odc.backend.service.ServiceAnnuaire;
import com.odc.backend.service.ServiceUtilisateurConnecte;

/** Annuaire des membres : GET /membres et GET /membres/{id}, pour tout utilisateur connecté. */
@RestController
@RequestMapping("/membres")
public class ControleurMembres {

    private final ServiceAnnuaire serviceAnnuaire;
    private final ServiceUtilisateurConnecte utilisateurConnecte;

    public ControleurMembres(ServiceAnnuaire serviceAnnuaire, ServiceUtilisateurConnecte utilisateurConnecte) {
        this.serviceAnnuaire = serviceAnnuaire;
        this.utilisateurConnecte = utilisateurConnecte;
    }

    /** Membres actifs, paginés ; filtres formation (id), enLigne, role et nom (début du nom ou du prénom). */
    @PreAuthorize("isAuthenticated()")
    @GetMapping
    public Page<MembreReponse> lister(Principal principal,
            @RequestParam(required = false) Long formation,
            @RequestParam(defaultValue = "false") boolean enLigne,
            @RequestParam(required = false) Role role,
            @RequestParam(required = false) String nom,
            @RequestParam(required = false) CategorieMembre categorie,
            @RequestParam(required = false) TriMembres tri,
            @PageableDefault(size = 20) Pageable pageable) {
        utilisateurConnecte.actif(principal);
        return serviceAnnuaire.lister(formation, enLigne, role, nom, categorie, tri, pageable);
    }

    /** Compteurs « Tous », « Membres », « Modérateurs », « Administrateurs » et « En ligne » ; formation=… pour filtrer. */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/compteurs")
    public CompteursMembresReponse compteurs(Principal principal, @RequestParam(required = false) Long formation) {
        utilisateurConnecte.actif(principal);
        return serviceAnnuaire.compteurs(formation);
    }

    /** Profil public d'un membre et sa relation avec l'utilisateur connecté. */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/{id}")
    public MembreDetailReponse profil(Principal principal, @PathVariable Long id) {
        return serviceAnnuaire.profil(utilisateurConnecte.actif(principal), id);
    }
}
