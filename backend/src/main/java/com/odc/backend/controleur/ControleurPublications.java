package com.odc.backend.controleur;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.time.Duration;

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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.odc.backend.dto.CompteursPublicationsReponse;
import com.odc.backend.dto.ContributionsReponse;
import com.odc.backend.dto.PublicationReponse;
import com.odc.backend.dto.PublicationRequete;
import com.odc.backend.dto.ReactionReponse;
import com.odc.backend.dto.SondageReponse;
import com.odc.backend.dto.VoteRequete;
import com.odc.backend.entite.TypeImage;
import com.odc.backend.service.ServicePublications;
import com.odc.backend.service.ServiceSondages;
import com.odc.backend.service.ServiceUtilisateurConnecte;

import jakarta.validation.Valid;

/**
 * Fil de la communauté : publications, image, j'aime et signets, pour tout
 * utilisateur connecté (seulement ce qu'il peut voir), plus ses publications
 * enregistrées et les contributions d'un membre.
 */
@RestController
public class ControleurPublications {

    private final ServicePublications servicePublications;
    private final ServiceUtilisateurConnecte utilisateurConnecte;
    private final ServiceSondages serviceSondages;

    public ControleurPublications(ServicePublications servicePublications,
            ServiceUtilisateurConnecte utilisateurConnecte, ServiceSondages serviceSondages) {
        this.servicePublications = servicePublications;
        this.utilisateurConnecte = utilisateurConnecte;
        this.serviceSondages = serviceSondages;
    }

    /** « Sondage de la semaine » : 200 avec la publication, ou 204 s'il n'y a aucun sondage ouvert. */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/publications/sondage-en-cours")
    public ResponseEntity<PublicationReponse> sondageEnCours(Principal principal,
            @RequestParam(required = false) Long groupe) {
        return servicePublications.sondageEnCours(utilisateurConnecte.actif(principal), groupe)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    /** Vote (ou change de vote) tant que le sondage est ouvert. */
    @PreAuthorize("isAuthenticated()")
    @PutMapping("/publications/{id}/sondage/vote")
    public SondageReponse voter(Principal principal, @PathVariable Long id, @Valid @RequestBody VoteRequete vote) {
        return serviceSondages.voter(utilisateurConnecte.actif(principal), id, vote.optionId());
    }

    /** Fil paginé, la plus récente d'abord ; filtres groupe et catégorie facultatifs. */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/publications")
    public Page<PublicationReponse> fil(Principal principal, @RequestParam(required = false) Long groupe,
            @RequestParam(required = false) Long categorie, @PageableDefault(size = 20) Pageable pageable) {
        return servicePublications.fil(utilisateurConnecte.actif(principal), groupe, categorie, pageable);
    }

    @PreAuthorize("isAuthenticated()")
    @GetMapping("/publications/compteurs")
    public CompteursPublicationsReponse compteurs(Principal principal, @RequestParam(required = false) Long groupe) {
        return servicePublications.compteurs(utilisateurConnecte.actif(principal), groupe);
    }

    @PreAuthorize("isAuthenticated()")
    @GetMapping("/publications/{id}")
    public PublicationReponse detail(Principal principal, @PathVariable Long id) {
        return servicePublications.detail(utilisateurConnecte.actif(principal), id);
    }

    @PreAuthorize("isAuthenticated()")
    @PostMapping(value = "/publications", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PublicationReponse> creer(Principal principal,
            @Valid @RequestBody PublicationRequete requete) {
        return cree(servicePublications.creer(utilisateurConnecte.actif(principal), requete, null));
    }

    /**
     * Publication avec fichier : partie « publication » (JSON), partie « image »
     * facultative et (lot 14) partie « fichier » (PDF) facultative.
     */
    @PreAuthorize("isAuthenticated()")
    @PostMapping(value = "/publications", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<PublicationReponse> creerAvecImage(Principal principal,
            @Valid @RequestPart("publication") PublicationRequete requete,
            @RequestPart(value = "image", required = false) MultipartFile image,
            @RequestPart(value = "fichier", required = false) MultipartFile fichier) {
        return cree(servicePublications.creer(utilisateurConnecte.actif(principal), requete, image, fichier));
    }

    @PreAuthorize("isAuthenticated()")
    @PutMapping(value = "/publications/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public PublicationReponse modifier(Principal principal, @PathVariable Long id,
            @Valid @RequestBody PublicationRequete requete) {
        return servicePublications.modifier(utilisateurConnecte.actif(principal), id, requete, null);
    }

    @PreAuthorize("isAuthenticated()")
    @PutMapping(value = "/publications/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public PublicationReponse modifierAvecImage(Principal principal, @PathVariable Long id,
            @Valid @RequestPart("publication") PublicationRequete requete,
            @RequestPart(value = "image", required = false) MultipartFile image,
            @RequestPart(value = "fichier", required = false) MultipartFile fichier) {
        return servicePublications.modifier(utilisateurConnecte.actif(principal), id, requete, image, fichier);
    }

    @PreAuthorize("isAuthenticated()")
    @DeleteMapping("/publications/{id}")
    public ResponseEntity<Void> supprimer(Principal principal, @PathVariable Long id) {
        servicePublications.supprimer(utilisateurConnecte.actif(principal), id);
        return ResponseEntity.noContent().build();
    }

    /**
     * Image d'une publication, à charger avec le jeton. Gardée 24 h en cache
     * privé ; ETag fixe tant que l'image ne change pas (304 avec If-None-Match).
     */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/publications/{id}/image")
    public ResponseEntity<Resource> image(Principal principal, @PathVariable Long id,
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String siDifferent) {
        ServicePublications.ImageTelechargee image = servicePublications.image(utilisateurConnecte.actif(principal),
                id);
        CacheControl cache = CacheControl.maxAge(Duration.ofDays(1)).cachePrivate();
        if (Etags.correspond(siDifferent, image.etag())) {
            return ResponseEntity.status(304).eTag(image.etag()).cacheControl(cache).build();
        }
        return ResponseEntity.ok()
                .contentType(typeMedia(image.type()))
                .contentLength(image.taille())
                .cacheControl(cache)
                .eTag(image.etag())
                .body(image.fichier());
    }

    /**
     * PDF joint à une publication (lot 14), à télécharger avec le jeton. Même cache
     * que l'image : 24 h en cache privé, ETag fixe tant que le fichier ne change pas.
     */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/publications/{id}/fichier")
    public ResponseEntity<Resource> fichier(Principal principal, @PathVariable Long id,
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String siDifferent) {
        ServicePublications.FichierTelecharge fichier = servicePublications.fichier(
                utilisateurConnecte.actif(principal), id);
        CacheControl cache = CacheControl.maxAge(Duration.ofDays(1)).cachePrivate();
        if (Etags.correspond(siDifferent, fichier.etag())) {
            return ResponseEntity.status(304).eTag(fichier.etag()).cacheControl(cache).build();
        }
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(fichier.nomOrigine(), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(fichier.taille())
                .cacheControl(cache)
                .eTag(fichier.etag())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(fichier.fichier());
    }

    @PreAuthorize("isAuthenticated()")
    @PutMapping("/publications/{id}/reaction")
    public ReactionReponse aimer(Principal principal, @PathVariable Long id) {
        return servicePublications.aimer(utilisateurConnecte.actif(principal), id);
    }

    @PreAuthorize("isAuthenticated()")
    @DeleteMapping("/publications/{id}/reaction")
    public ReactionReponse nePlusAimer(Principal principal, @PathVariable Long id) {
        return servicePublications.nePlusAimer(utilisateurConnecte.actif(principal), id);
    }

    @PreAuthorize("isAuthenticated()")
    @PutMapping("/publications/{id}/enregistrement")
    public ResponseEntity<Void> enregistrer(Principal principal, @PathVariable Long id) {
        servicePublications.enregistrer(utilisateurConnecte.actif(principal), id);
        return ResponseEntity.noContent().build();
    }

    @PreAuthorize("isAuthenticated()")
    @DeleteMapping("/publications/{id}/enregistrement")
    public ResponseEntity<Void> retirerEnregistrement(Principal principal, @PathVariable Long id) {
        servicePublications.retirerEnregistrement(utilisateurConnecte.actif(principal), id);
        return ResponseEntity.noContent().build();
    }

    /** Mes publications enregistrées (tout utilisateur connecté, administrateurs compris). */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/moi/publications-enregistrees")
    public Page<PublicationReponse> enregistrees(Principal principal, @PageableDefault(size = 20) Pageable pageable) {
        return servicePublications.enregistrees(utilisateurConnecte.actif(principal), pageable);
    }

    /** « Contributions · 12 » : nombre et dernières publications de ce membre que je peux voir. */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/membres/{id}/contributions")
    public ContributionsReponse contributions(Principal principal, @PathVariable Long id,
            @RequestParam(defaultValue = "3") int limite) {
        return servicePublications.contributions(utilisateurConnecte.actif(principal), id, limite);
    }

    private static ResponseEntity<PublicationReponse> cree(PublicationReponse publication) {
        return ResponseEntity.created(URI.create("/publications/" + publication.id())).body(publication);
    }

    private static MediaType typeMedia(TypeImage type) {
        return switch (type) {
            case JPG -> MediaType.IMAGE_JPEG;
            case PNG -> MediaType.IMAGE_PNG;
            case WEBP -> MediaType.parseMediaType("image/webp");
        };
    }
}
