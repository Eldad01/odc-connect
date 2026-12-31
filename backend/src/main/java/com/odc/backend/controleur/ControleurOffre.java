package com.odc.backend.controleur;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.Principal;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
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
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.odc.backend.dto.OffreModificationPartielleRequete;
import com.odc.backend.dto.OffreReponse;
import com.odc.backend.dto.OffreRequete;
import com.odc.backend.dto.OffreResumeReponse;
import com.odc.backend.entite.StatutOffre;
import com.odc.backend.entite.TypeOffre;
import com.odc.backend.entite.TriOffres;
import com.odc.backend.dto.CompteursOffresReponse;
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

    /**
     * Liste paginée, filtrable par formation, mot-clé, statut (ADMIN), mes formations
     * et type d'offre ; tri RECENTES (par défaut) ou DATE_LIMITE.
     */
    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public Page<OffreResumeReponse> lister(Principal principal,
            @RequestParam(required = false) Long formation,
            @RequestParam(required = false) String motCle,
            @RequestParam(required = false) StatutOffre statut,
            @RequestParam(defaultValue = "false") boolean mesFormations,
            @RequestParam(required = false) TypeOffre type,
            @RequestParam(required = false) TriOffres tri,
            Pageable pageable) {
        return serviceOffre.lister(principal, formation, motCle, statut, mesFormations, type,
                tri == null ? TriOffres.RECENTES : tri, pageable);
    }

    /** Nombre d'offres par type, avec les mêmes filtres que la liste (« Toutes 24 · Stages 9… »). */
    @GetMapping("/compteurs")
    @PreAuthorize("isAuthenticated()")
    public CompteursOffresReponse compteurs(Principal principal,
            @RequestParam(required = false) Long formation,
            @RequestParam(required = false) String motCle,
            @RequestParam(required = false) StatutOffre statut,
            @RequestParam(defaultValue = "false") boolean mesFormations) {
        return serviceOffre.compteurs(principal, formation, motCle, statut, mesFormations);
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

    /**
     * Publication en multipart : une partie « offre » (le JSON de POST /offres)
     * et une partie « pdf » facultative. Si le PDF est refusé, l'offre n'est pas créée.
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<OffreReponse> creerAvecPdf(Principal principal,
            @Valid @RequestPart("offre") OffreRequete requete,
            @RequestPart(value = "pdf", required = false) MultipartFile pdf) {
        OffreReponse creee = serviceOffre.creer(principal, requete, pdf);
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

    /** Ajoute ou remplace le PDF de l'offre (PDF seulement, 10 Mo au plus). */
    @PostMapping(value = "/{id}/pdf", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    public OffreReponse ajouterPdf(Principal principal, @PathVariable Long id,
            @RequestPart("fichier") MultipartFile fichier) {
        return serviceOffre.ajouterPdf(principal, id, fichier);
    }

    /** Retire le PDF de l'offre (409 si c'est le seul moyen de candidater). */
    @DeleteMapping("/{id}/pdf")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> supprimerPdf(Principal principal, @PathVariable Long id) {
        serviceOffre.supprimerPdf(principal, id);
        return ResponseEntity.noContent().build();
    }

    /** Télécharge le PDF de l'offre (tout utilisateur connecté). */
    @GetMapping("/{id}/pdf")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Resource> telechargerPdf(@PathVariable Long id) {
        ServiceOffre.TelechargementPdf pdf = serviceOffre.telechargerPdf(id);
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(pdf.nomFichier(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(pdf.taille())
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(pdf.fichier());
    }
}
