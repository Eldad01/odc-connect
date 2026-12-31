package com.odc.backend.controleur;

import java.security.Principal;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.odc.backend.dto.CoordonneesRequete;
import com.odc.backend.dto.MaZoneReponse;
import com.odc.backend.dto.PartagePositionReponse;
import com.odc.backend.dto.PartagePositionRequete;
import com.odc.backend.dto.PositionMembreReponse;
import com.odc.backend.dto.PresDeMoiReponse;
import com.odc.backend.dto.ReglagesPositionReponse;
import com.odc.backend.dto.ReglagesPositionRequete;
import com.odc.backend.entite.FiltreCarte;
import com.odc.backend.service.ServicePositions;
import com.odc.backend.service.ServiceUtilisateurConnecte;
import com.odc.backend.service.VersionCarte;

import jakarta.validation.Valid;

/** Partage de position et carte des membres (lot 12), pour tout utilisateur connecté. */
@RestController
@RequestMapping("/positions")
public class ControleurPositions {

    private final ServicePositions servicePositions;
    private final ServiceUtilisateurConnecte utilisateurConnecte;
    private final VersionCarte versionCarte;

    public ControleurPositions(ServicePositions servicePositions, ServiceUtilisateurConnecte utilisateurConnecte,
            VersionCarte versionCarte) {
        this.servicePositions = servicePositions;
        this.utilisateurConnecte = utilisateurConnecte;
        this.versionCarte = versionCarte;
    }

    /**
     * Positions que l'utilisateur connecté a le droit de voir, appelée toutes les
     * 5 secondes : si If-None-Match contient l'ETag actuel, 304 sans aucune requête
     * à la base (voir VersionCarte).
     */
    @PreAuthorize("isAuthenticated()")
    @GetMapping
    public ResponseEntity<Page<PositionMembreReponse>> visibles(Principal principal,
            @RequestParam(defaultValue = "TOUS") FiltreCarte filtre,
            @RequestParam(required = false) Long groupe,
            @PageableDefault(size = 20) Pageable pageable,
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String siDifferent) {
        Long id = ServiceUtilisateurConnecte.identifiantDuJeton(principal);
        String etag = id == null ? null : versionCarte.etag(id, filtre + "-" + (groupe == null ? "" : groupe)
                + "-" + pageable.getPageNumber() + "-" + pageable.getPageSize());
        if (etag != null && Etags.correspond(siDifferent, etag)) {
            return Etags.pasModifie(etag);
        }
        Page<PositionMembreReponse> positions = servicePositions.visibles(utilisateurConnecte.actif(principal),
                filtre, groupe, pageable);
        ResponseEntity.BodyBuilder reponse = ResponseEntity.ok();
        if (etag != null) {
            reponse.eTag(etag);
        }
        return reponse.body(positions);
    }

    /** « Près de vous » (D05) : les membres les plus proches, avec leur catégorie de proximité. */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/pres-de-moi")
    public List<PresDeMoiReponse> presDeMoi(Principal principal, @RequestParam(defaultValue = "5") int limite) {
        return servicePositions.presDeMoi(utilisateurConnecte.actif(principal), limite);
    }

    /** Encadré carte de l'accueil (D01) : ma zone et le nombre de membres dans ma zone. */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/ma-zone")
    public MaZoneReponse maZone(Principal principal) {
        return servicePositions.maZone(utilisateurConnecte.actif(principal));
    }

    /** Réglages de la carte (D15, M14) : activé, niveau, visibilité, ce que voient les autres. */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/reglages")
    public ReglagesPositionReponse reglages(Principal principal) {
        return servicePositions.reglages(utilisateurConnecte.actif(principal));
    }

    /** Change les réglages de la carte ; seuls les champs envoyés changent. */
    @PreAuthorize("isAuthenticated()")
    @PatchMapping("/reglages")
    public ReglagesPositionReponse modifierReglages(Principal principal,
            @RequestBody ReglagesPositionRequete requete) {
        return servicePositions.modifierReglages(utilisateurConnecte.actif(principal), requete);
    }

    /** Mon partage actuel, ou le mode fantôme. */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/moi")
    public PartagePositionReponse lire(Principal principal) {
        return servicePositions.lire(utilisateurConnecte.actif(principal));
    }

    /** Active ou modifie le partage (gardé pour la compatibilité ; durée et confirmeTous ignorés). */
    @PreAuthorize("isAuthenticated()")
    @PutMapping("/moi")
    public PartagePositionReponse regler(Principal principal, @Valid @RequestBody PartagePositionRequete requete) {
        return servicePositions.regler(utilisateurConnecte.actif(principal), requete);
    }

    /** Met à jour la dernière position, arrondie au niveau choisi. */
    @PreAuthorize("isAuthenticated()")
    @PostMapping("/moi/coordonnees")
    public PartagePositionReponse placer(Principal principal, @Valid @RequestBody CoordonneesRequete requete) {
        return servicePositions.placer(utilisateurConnecte.actif(principal), requete.latitude(),
                requete.longitude(), requete.precisionMetres());
    }

    /** Arrête le partage et efface la position ; 204. */
    @PreAuthorize("isAuthenticated()")
    @DeleteMapping("/moi")
    public ResponseEntity<Void> arreter(Principal principal) {
        servicePositions.arreter(utilisateurConnecte.actif(principal));
        return ResponseEntity.noContent().build();
    }
}
