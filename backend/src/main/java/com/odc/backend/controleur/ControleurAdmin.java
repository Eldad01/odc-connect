package com.odc.backend.controleur;

import java.security.Principal;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.odc.backend.dto.TableauDeBordReponse;
import com.odc.backend.service.ServiceTableauDeBord;
import com.odc.backend.service.ServiceUtilisateurConnecte;

/** Espace administrateur : GET /admin/tableau-de-bord. */
@RestController
@RequestMapping("/admin")
public class ControleurAdmin {

    private final ServiceTableauDeBord serviceTableauDeBord;
    private final ServiceUtilisateurConnecte utilisateurConnecte;

    public ControleurAdmin(ServiceTableauDeBord serviceTableauDeBord, ServiceUtilisateurConnecte utilisateurConnecte) {
        this.serviceTableauDeBord = serviceTableauDeBord;
        this.utilisateurConnecte = utilisateurConnecte;
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/tableau-de-bord")
    public TableauDeBordReponse tableauDeBord(Principal principal) {
        utilisateurConnecte.administrateurActif(principal);
        return serviceTableauDeBord.tableauDeBord();
    }
}
