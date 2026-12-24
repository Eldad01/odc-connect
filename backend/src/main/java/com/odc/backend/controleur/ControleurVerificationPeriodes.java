package com.odc.backend.controleur;

import java.nio.charset.StandardCharsets;
import java.security.Principal;

import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.odc.backend.dto.PeriodeVerificationReponse;
import com.odc.backend.dto.VerificationPeriodeRequete;
import com.odc.backend.entite.StatutVerification;
import com.odc.backend.service.ServiceAttestations;
import com.odc.backend.service.ServiceAttestations.TelechargementAttestation;
import com.odc.backend.service.ServiceVerificationPeriodes;

import jakarta.validation.Valid;

/**
 * Endpoints de vérification des formations suivies (US 10) :
 * GET /periodes?verification=EN_ATTENTE, GET /periodes/{id}/attestation et
 * PATCH /periodes/{id}/verification.
 * Les endpoints de vérification sont réservés à l'ADMIN ; le téléchargement
 * de l'attestation est réservé à son propriétaire ou à un administrateur
 * (RG 15), contrôle fait dans ServiceAttestations. Les droits ADMIN seront
 * aussi appliqués par la configuration de sécurité (partie d'Isabel).
 */
@RestController
@RequestMapping("/periodes")
public class ControleurVerificationPeriodes {

    private final ServiceVerificationPeriodes serviceVerificationPeriodes;
    private final ServiceAttestations serviceAttestations;

    public ControleurVerificationPeriodes(ServiceVerificationPeriodes serviceVerificationPeriodes,
            ServiceAttestations serviceAttestations) {
        this.serviceVerificationPeriodes = serviceVerificationPeriodes;
        this.serviceAttestations = serviceAttestations;
    }

    /**
     * Liste paginée (20 par défaut, 100 au maximum) des périodes à vérifier,
     * avec l'historique des périodes déjà validées de chaque parcours.
     */
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping
    public Page<PeriodeVerificationReponse> lister(Principal principal,
            @RequestParam(required = false) StatutVerification verification,
            @PageableDefault(size = 20) Pageable pageable) {
        return serviceVerificationPeriodes.lister(principal, verification, pageable);
    }

    /** Télécharge l'attestation d'une période (propriétaire ou ADMIN, RG 15). */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/{id}/attestation")
    public ResponseEntity<Resource> telecharger(Principal principal, @PathVariable Long id) {
        TelechargementAttestation telechargement = serviceAttestations.telecharger(principal, id);
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(telechargement.nomFichier(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(telechargement.typeContenu())
                .contentLength(telechargement.taille())
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(telechargement.fichier());
    }

    /**
     * Valide ou refuse une période déclarée. En cas de refus, le motif est
     * obligatoire. Un e-mail est envoyé au participant après la décision.
     */
    @PreAuthorize("hasRole('ADMIN')")
    @PatchMapping(value = "/{id}/verification", consumes = MediaType.APPLICATION_JSON_VALUE)
    public PeriodeVerificationReponse verifier(Principal principal, @PathVariable Long id,
            @Valid @RequestBody VerificationPeriodeRequete requete) {
        return serviceVerificationPeriodes.verifier(principal, id, requete);
    }
}
