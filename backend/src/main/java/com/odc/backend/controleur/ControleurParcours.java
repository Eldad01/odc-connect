package com.odc.backend.controleur;

import java.net.URI;
import java.security.Principal;
import java.time.LocalDate;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.odc.backend.dto.ParcoursReponse;
import com.odc.backend.dto.PeriodeParcoursReponse;
import com.odc.backend.entite.StatutParcours;
import com.odc.backend.service.ServiceParcours;

/**
 * Endpoints des formations suivies du participant connecte (US 10).
 * GET et POST /moi/parcours, PUT et DELETE /moi/periodes/{id}.
 * Le participant est lu dans le Principal (jete par la securite d'Isabel) ;
 * les droits PARTICIPANT sur /moi/** seront appliques par sa configuration.
 */
@RestController
public class ControleurParcours {

    private final ServiceParcours serviceParcours;

    public ControleurParcours(ServiceParcours serviceParcours) {
        this.serviceParcours = serviceParcours;
    }

    /** Parcours du participant connecte, avec leurs formations et leurs periodes. */
    @PreAuthorize("hasRole('PARTICIPANT')")
    @GetMapping("/moi/parcours")
    public Page<ParcoursReponse> lister(Principal principal,
            @PageableDefault(size = 20) Pageable pageable) {
        return serviceParcours.lister(principal, pageable);
    }

    /**
     * Declarer une formation suivie (multipart : formationId, dateDebut, dateFin,
     * statut, certificatObtenu et fichier). La periode est creee EN_ATTENTE.
     */
    @PreAuthorize("hasRole('PARTICIPANT')")
    @PostMapping(value = "/moi/parcours", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<PeriodeParcoursReponse> declarer(
            Principal principal,
            @RequestParam Long formationId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateDebut,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFin,
            @RequestParam StatutParcours statut,
            @RequestParam(defaultValue = "false") boolean certificatObtenu,
            @RequestPart("fichier") MultipartFile fichier) {
        PeriodeParcoursReponse creee = serviceParcours.declarer(principal, formationId, dateDebut, dateFin,
                statut, certificatObtenu, fichier);
        return ResponseEntity.created(URI.create("/moi/periodes/" + creee.id())).body(creee);
    }

    /**
     * Modifier une de ses periodes en attente ou refusee. Le fichier
     * d'attestation est facultatif : s'il est fourni, il remplace l'ancien.
     */
    @PreAuthorize("hasRole('PARTICIPANT')")
    @PutMapping(value = "/moi/periodes/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public PeriodeParcoursReponse modifier(
            Principal principal,
            @PathVariable Long id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateDebut,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFin,
            @RequestParam StatutParcours statut,
            @RequestParam(defaultValue = "false") boolean certificatObtenu,
            @RequestPart(value = "fichier", required = false) MultipartFile fichier) {
        return serviceParcours.modifier(principal, id, dateDebut, dateFin, statut, certificatObtenu, fichier);
    }

    /** Supprimer une de ses periodes en attente ou refusee. */
    @PreAuthorize("hasRole('PARTICIPANT')")
    @DeleteMapping("/moi/periodes/{id}")
    public ResponseEntity<Void> supprimer(Principal principal, @PathVariable Long id) {
        serviceParcours.supprimer(principal, id);
        return ResponseEntity.noContent().build();
    }
}
