package com.odc.backend.controleur;

import java.security.Principal;
import java.time.LocalDate;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.RequestParam;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.odc.backend.dto.JournalAdminReponse;
import com.odc.backend.dto.TableauDeBordReponse;
import com.odc.backend.entite.ActionAdmin;
import com.odc.backend.entite.TypeCibleJournal;
import com.odc.backend.service.ServiceJournalAdmin;
import com.odc.backend.service.ServiceTableauDeBord;
import com.odc.backend.service.ServiceUtilisateurConnecte;

/** Espace administrateur : GET /admin/tableau-de-bord et GET /admin/journal (lecture seule). */
@RestController
@RequestMapping("/admin")
public class ControleurAdmin {

    private final ServiceTableauDeBord serviceTableauDeBord;
    private final ServiceUtilisateurConnecte utilisateurConnecte;
    private final ServiceJournalAdmin serviceJournal;

    public ControleurAdmin(ServiceTableauDeBord serviceTableauDeBord, ServiceUtilisateurConnecte utilisateurConnecte,
            ServiceJournalAdmin serviceJournal) {
        this.serviceTableauDeBord = serviceTableauDeBord;
        this.utilisateurConnecte = utilisateurConnecte;
        this.serviceJournal = serviceJournal;
    }

    /** Journal des actions des administrateurs, la plus récente d'abord ; filtres facultatifs. */
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/journal")
    public Page<JournalAdminReponse> journal(Principal principal, @RequestParam(required = false) Long admin,
            @RequestParam(required = false) ActionAdmin action,
            @RequestParam(required = false) TypeCibleJournal typeCible,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au,
            @PageableDefault(size = 20) Pageable pageable) {
        utilisateurConnecte.administrateurActif(principal);
        return serviceJournal.lister(admin, action, typeCible, du, au, pageable);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/tableau-de-bord")
    public TableauDeBordReponse tableauDeBord(Principal principal) {
        utilisateurConnecte.administrateurActif(principal);
        return serviceTableauDeBord.tableauDeBord();
    }
}
