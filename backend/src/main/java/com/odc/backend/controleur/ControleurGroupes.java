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
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.odc.backend.dto.GroupeDetailReponse;
import com.odc.backend.dto.GroupeReponse;
import com.odc.backend.dto.GroupeRequete;
import com.odc.backend.dto.MembreGroupeReponse;
import com.odc.backend.dto.MembreGroupeRequete;
import com.odc.backend.dto.RoleGroupeRequete;
import com.odc.backend.entite.RoleGroupe;
import com.odc.backend.service.ServiceGroupes;
import com.odc.backend.service.ServiceUtilisateurConnecte;

import jakarta.validation.Valid;

/**
 * Groupes (promotions d'une formation) et rôles de leurs membres. Lecture pour
 * tout utilisateur connecté (un participant ne voit que ses groupes) ; écriture
 * réservée à l'administrateur.
 */
@RestController
@RequestMapping("/groupes")
public class ControleurGroupes {

    private final ServiceGroupes serviceGroupes;
    private final ServiceUtilisateurConnecte utilisateurConnecte;

    public ControleurGroupes(ServiceGroupes serviceGroupes, ServiceUtilisateurConnecte utilisateurConnecte) {
        this.serviceGroupes = serviceGroupes;
        this.utilisateurConnecte = utilisateurConnecte;
    }

    /** Mes groupes (tous pour l'administrateur), avec nombre de membres et nombre en ligne. */
    @PreAuthorize("isAuthenticated()")
    @GetMapping
    public Page<GroupeReponse> lister(Principal principal, @PageableDefault(size = 20) Pageable pageable) {
        return serviceGroupes.lister(utilisateurConnecte.actif(principal), pageable);
    }

    /** Détail d'un groupe : nombres, mon rôle, modérateurs et formateurs. */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/{id}")
    public GroupeDetailReponse detail(Principal principal, @PathVariable Long id) {
        return serviceGroupes.detail(utilisateurConnecte.actif(principal), id);
    }

    /** Membres paginés ; filtres facultatifs role et enLigne. */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/{id}/membres")
    public Page<MembreGroupeReponse> membres(Principal principal, @PathVariable Long id,
            @RequestParam(required = false) RoleGroupe role,
            @RequestParam(defaultValue = "false") boolean enLigne,
            @PageableDefault(size = 20) Pageable pageable) {
        return serviceGroupes.membres(utilisateurConnecte.actif(principal), id, role, enLigne, pageable);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping
    public ResponseEntity<GroupeDetailReponse> creer(Principal principal, @Valid @RequestBody GroupeRequete requete) {
        utilisateurConnecte.administrateurActif(principal);
        GroupeDetailReponse groupe = serviceGroupes.creer(requete);
        return ResponseEntity.created(URI.create("/groupes/" + groupe.id())).body(groupe);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping("/{id}")
    public GroupeDetailReponse modifier(Principal principal, @PathVariable Long id,
            @Valid @RequestBody GroupeRequete requete) {
        return serviceGroupes.modifier(utilisateurConnecte.administrateurActif(principal), id, requete);
    }

    /** Suppression d'un groupe vide (409 s'il a encore des membres). */
    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> supprimer(Principal principal, @PathVariable Long id) {
        utilisateurConnecte.administrateurActif(principal);
        serviceGroupes.supprimer(id);
        return ResponseEntity.noContent().build();
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/{id}/membres")
    public ResponseEntity<MembreGroupeReponse> ajouterMembre(Principal principal, @PathVariable Long id,
            @Valid @RequestBody MembreGroupeRequete requete) {
        utilisateurConnecte.administrateurActif(principal);
        MembreGroupeReponse membre = serviceGroupes.ajouterMembre(id, requete.utilisateurId(), requete.role());
        return ResponseEntity.created(URI.create("/groupes/" + id + "/membres/" + membre.utilisateurId()))
                .body(membre);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PatchMapping("/{id}/membres/{utilisateurId}")
    public MembreGroupeReponse changerRole(Principal principal, @PathVariable Long id,
            @PathVariable Long utilisateurId, @Valid @RequestBody RoleGroupeRequete requete) {
        utilisateurConnecte.administrateurActif(principal);
        return serviceGroupes.changerRole(id, utilisateurId, requete.role());
    }

    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/{id}/membres/{utilisateurId}")
    public ResponseEntity<Void> retirerMembre(Principal principal, @PathVariable Long id,
            @PathVariable Long utilisateurId) {
        utilisateurConnecte.administrateurActif(principal);
        serviceGroupes.retirerMembre(id, utilisateurId);
        return ResponseEntity.noContent().build();
    }
}
