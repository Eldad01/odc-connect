package com.odc.backend.controleur;

import java.net.URI;
import java.security.Principal;
import java.time.Duration;
import java.util.List;

import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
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
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.odc.backend.dto.ImageGroupeReponse;
import com.odc.backend.dto.LegendeRequete;
import com.odc.backend.dto.PhotoGroupeReponse;
import com.odc.backend.dto.VideoGroupeReponse;
import com.odc.backend.dto.VideoGroupeRequete;
import com.odc.backend.entite.TypeImage;
import com.odc.backend.service.ServiceMediasGroupes;
import com.odc.backend.service.ServiceMediasGroupes.ImageTelechargee;
import com.odc.backend.service.ServiceUtilisateurConnecte;

import jakarta.validation.Valid;

/**
 * Médias d'un groupe (lot 14) : bannière, vidéo de présentation et galerie de
 * photos. Lecture : membres du groupe et administrateur. Gestion : administrateur
 * et formateurs du groupe (règles dans ServiceMediasGroupes). Les images se
 * chargent avec le jeton ; 24 h en cache privé, ETag (304 avec If-None-Match).
 */
@RestController
@RequestMapping("/groupes/{id}")
public class ControleurMediasGroupes {

    private final ServiceMediasGroupes serviceMedias;
    private final ServiceUtilisateurConnecte utilisateurConnecte;

    public ControleurMediasGroupes(ServiceMediasGroupes serviceMedias, ServiceUtilisateurConnecte utilisateurConnecte) {
        this.serviceMedias = serviceMedias;
        this.utilisateurConnecte = utilisateurConnecte;
    }

    // ---------------------------------------------------------------- bannière

    @PreAuthorize("isAuthenticated()")
    @GetMapping("/banniere")
    public ResponseEntity<Resource> banniere(Principal principal, @PathVariable Long id,
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String siDifferent) {
        return image(serviceMedias.banniere(utilisateurConnecte.actif(principal), id), siDifferent);
    }

    /** Remplace la bannière : partie « image » (JPG, PNG ou WebP, 5 Mo au plus). */
    @PreAuthorize("isAuthenticated()")
    @PutMapping(value = "/banniere", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImageGroupeReponse changerBanniere(Principal principal, @PathVariable Long id,
            @RequestPart("image") MultipartFile image) {
        return serviceMedias.changerBanniere(utilisateurConnecte.actif(principal), id, image);
    }

    @PreAuthorize("isAuthenticated()")
    @DeleteMapping("/banniere")
    public ResponseEntity<Void> retirerBanniere(Principal principal, @PathVariable Long id) {
        serviceMedias.retirerBanniere(utilisateurConnecte.actif(principal), id);
        return ResponseEntity.noContent().build();
    }

    // ---------------------------------------------------------------- vidéo

    @PreAuthorize("isAuthenticated()")
    @PutMapping("/video")
    public VideoGroupeReponse definirVideo(Principal principal, @PathVariable Long id,
            @Valid @RequestBody VideoGroupeRequete requete) {
        return serviceMedias.definirVideo(utilisateurConnecte.actif(principal), id, requete);
    }

    @PreAuthorize("isAuthenticated()")
    @DeleteMapping("/video")
    public ResponseEntity<Void> retirerVideo(Principal principal, @PathVariable Long id) {
        serviceMedias.retirerVideo(utilisateurConnecte.actif(principal), id);
        return ResponseEntity.noContent().build();
    }

    // ---------------------------------------------------------------- galerie

    @PreAuthorize("isAuthenticated()")
    @GetMapping("/photos")
    public List<PhotoGroupeReponse> photos(Principal principal, @PathVariable Long id) {
        return serviceMedias.photos(utilisateurConnecte.actif(principal), id);
    }

    /** Ajoute une photo : partie « image » et champ « legende » facultatif (150 caractères au plus) ; 201. */
    @PreAuthorize("isAuthenticated()")
    @PostMapping(value = "/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<PhotoGroupeReponse> ajouterPhoto(Principal principal, @PathVariable Long id,
            @RequestPart("image") MultipartFile image,
            @RequestParam(value = "legende", required = false) String legende) {
        PhotoGroupeReponse photo = serviceMedias.ajouterPhoto(utilisateurConnecte.actif(principal), id, image,
                legende);
        return ResponseEntity.created(URI.create("/groupes/" + id + "/photos/" + photo.id())).body(photo);
    }

    @PreAuthorize("isAuthenticated()")
    @PatchMapping("/photos/{photoId}")
    public PhotoGroupeReponse modifierLegende(Principal principal, @PathVariable Long id, @PathVariable Long photoId,
            @Valid @RequestBody LegendeRequete requete) {
        return serviceMedias.modifierLegende(utilisateurConnecte.actif(principal), id, photoId, requete.legende());
    }

    @PreAuthorize("isAuthenticated()")
    @DeleteMapping("/photos/{photoId}")
    public ResponseEntity<Void> supprimerPhoto(Principal principal, @PathVariable Long id,
            @PathVariable Long photoId) {
        serviceMedias.supprimerPhoto(utilisateurConnecte.actif(principal), id, photoId);
        return ResponseEntity.noContent().build();
    }

    @PreAuthorize("isAuthenticated()")
    @GetMapping("/photos/{photoId}/image")
    public ResponseEntity<Resource> photo(Principal principal, @PathVariable Long id, @PathVariable Long photoId,
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String siDifferent) {
        return image(serviceMedias.photo(utilisateurConnecte.actif(principal), id, photoId), siDifferent);
    }

    // ---------------------------------------------------------------- outils

    private static ResponseEntity<Resource> image(ImageTelechargee image, String siDifferent) {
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

    private static MediaType typeMedia(TypeImage type) {
        return switch (type) {
            case JPG -> MediaType.IMAGE_JPEG;
            case PNG -> MediaType.IMAGE_PNG;
            case WEBP -> MediaType.parseMediaType("image/webp");
        };
    }
}
