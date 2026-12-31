package com.odc.backend.controleur;

import java.security.Principal;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.odc.backend.dto.ProfilReponse;
import com.odc.backend.dto.ProfilRequete;
import com.odc.backend.service.ServiceProfil;
import com.odc.backend.service.ServiceUtilisateurConnecte;

import jakarta.validation.Valid;

/** Mon profil : GET et PATCH /moi/profil, pour tout utilisateur connecté (ADMIN compris). */
@RestController
@RequestMapping("/moi/profil")
public class ControleurProfil {

    private final ServiceProfil serviceProfil;
    private final ServiceUtilisateurConnecte utilisateurConnecte;

    public ControleurProfil(ServiceProfil serviceProfil, ServiceUtilisateurConnecte utilisateurConnecte) {
        this.serviceProfil = serviceProfil;
        this.utilisateurConnecte = utilisateurConnecte;
    }

    @PreAuthorize("isAuthenticated()")
    @GetMapping
    public ProfilReponse lire(Principal principal) {
        return serviceProfil.lire(utilisateurConnecte.actif(principal));
    }

    @PreAuthorize("isAuthenticated()")
    @PatchMapping
    public ProfilReponse modifier(Principal principal, @Valid @RequestBody ProfilRequete requete) {
        return serviceProfil.modifier(utilisateurConnecte.actif(principal), requete);
    }
}
