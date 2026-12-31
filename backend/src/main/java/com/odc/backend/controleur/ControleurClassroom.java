package com.odc.backend.controleur;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.time.Duration;
import java.util.List;

import org.springframework.core.io.Resource;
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

import com.odc.backend.dto.ClassroomReponse;
import com.odc.backend.dto.ModuleReponse;
import com.odc.backend.dto.ModuleRequete;
import com.odc.backend.dto.OrdreRequete;
import com.odc.backend.dto.ParcoursRequete;
import com.odc.backend.dto.ProgressionReponse;
import com.odc.backend.dto.RessourceDetailReponse;
import com.odc.backend.dto.RessourceRequete;
import com.odc.backend.dto.RessourceResumeReponse;
import com.odc.backend.service.ServiceClassroom;
import com.odc.backend.service.ServiceUtilisateurConnecte;

import jakarta.validation.Valid;

/**
 * Classroom d'un groupe : lecture et progression pour les membres (et
 * l'administrateur), gestion par l'administrateur et les formateurs du groupe.
 */
@RestController
public class ControleurClassroom {

    private final ServiceClassroom serviceClassroom;
    private final ServiceUtilisateurConnecte utilisateurConnecte;

    public ControleurClassroom(ServiceClassroom serviceClassroom, ServiceUtilisateurConnecte utilisateurConnecte) {
        this.serviceClassroom = serviceClassroom;
        this.utilisateurConnecte = utilisateurConnecte;
    }

    // ---------------------------------------------------------------- lecture

    /** Parcours, modules, ressources, ma progression et la prochaine ressource (« Continuer »). */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/groupes/{id}/classroom")
    public ClassroomReponse classroom(Principal principal, @PathVariable Long id) {
        return serviceClassroom.classroom(utilisateurConnecte.actif(principal), id);
    }

    @PreAuthorize("isAuthenticated()")
    @GetMapping("/groupes/{id}/classroom/recentes")
    public List<RessourceResumeReponse> recentes(Principal principal, @PathVariable Long id,
            @RequestParam(defaultValue = "2") int limite) {
        return serviceClassroom.recentes(utilisateurConnecte.actif(principal), id, limite);
    }

    @PreAuthorize("isAuthenticated()")
    @GetMapping("/ressources/{id}")
    public RessourceDetailReponse detail(Principal principal, @PathVariable Long id) {
        return serviceClassroom.detail(utilisateurConnecte.actif(principal), id);
    }

    /** PDF d'une ressource, affiché dans le navigateur ; 24 h en cache privé, ETag et 304. */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/ressources/{id}/pdf")
    public ResponseEntity<Resource> pdf(Principal principal, @PathVariable Long id,
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String siDifferent) {
        ServiceClassroom.PdfTelecharge pdf = serviceClassroom.pdf(utilisateurConnecte.actif(principal), id);
        CacheControl cache = CacheControl.maxAge(Duration.ofDays(1)).cachePrivate();
        if (Etags.correspond(siDifferent, pdf.etag())) {
            return ResponseEntity.status(304).eTag(pdf.etag()).cacheControl(cache).build();
        }
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(pdf.taille())
                .cacheControl(cache)
                .eTag(pdf.etag())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(pdf.nomFichier(), StandardCharsets.UTF_8).build().toString())
                .body(pdf.fichier());
    }

    // ------------------------------------------------------------ progression

    @PreAuthorize("isAuthenticated()")
    @PutMapping("/ressources/{id}/terminee")
    public ProgressionReponse terminer(Principal principal, @PathVariable Long id) {
        return serviceClassroom.terminer(utilisateurConnecte.actif(principal), id);
    }

    @PreAuthorize("isAuthenticated()")
    @DeleteMapping("/ressources/{id}/terminee")
    public ProgressionReponse annulerTerminee(Principal principal, @PathVariable Long id) {
        return serviceClassroom.annulerTerminee(utilisateurConnecte.actif(principal), id);
    }

    // ---------------------------------------------------------------- gestion

    @PreAuthorize("isAuthenticated()")
    @PutMapping("/groupes/{id}/classroom")
    public ClassroomReponse definirParcours(Principal principal, @PathVariable Long id,
            @Valid @RequestBody ParcoursRequete requete) {
        return serviceClassroom.definirParcours(utilisateurConnecte.actif(principal), id, requete);
    }

    @PreAuthorize("isAuthenticated()")
    @DeleteMapping("/groupes/{id}/classroom")
    public ResponseEntity<Void> supprimerParcours(Principal principal, @PathVariable Long id) {
        serviceClassroom.supprimerParcours(utilisateurConnecte.actif(principal), id);
        return ResponseEntity.noContent().build();
    }

    @PreAuthorize("isAuthenticated()")
    @PostMapping("/groupes/{id}/classroom/modules")
    public ResponseEntity<ModuleReponse> ajouterModule(Principal principal, @PathVariable Long id,
            @Valid @RequestBody ModuleRequete requete) {
        ModuleReponse module = serviceClassroom.ajouterModule(utilisateurConnecte.actif(principal), id, requete);
        return ResponseEntity.created(URI.create("/classroom/modules/" + module.id())).body(module);
    }

    @PreAuthorize("isAuthenticated()")
    @PutMapping("/groupes/{id}/classroom/modules/ordre")
    public ClassroomReponse ordonnerModules(Principal principal, @PathVariable Long id,
            @Valid @RequestBody OrdreRequete ordre) {
        return serviceClassroom.ordonnerModules(utilisateurConnecte.actif(principal), id, ordre.ids());
    }

    @PreAuthorize("isAuthenticated()")
    @PutMapping("/classroom/modules/{id}")
    public ModuleReponse renommerModule(Principal principal, @PathVariable Long id,
            @Valid @RequestBody ModuleRequete requete) {
        return serviceClassroom.renommerModule(utilisateurConnecte.actif(principal), id, requete);
    }

    @PreAuthorize("isAuthenticated()")
    @DeleteMapping("/classroom/modules/{id}")
    public ResponseEntity<Void> supprimerModule(Principal principal, @PathVariable Long id) {
        serviceClassroom.supprimerModule(utilisateurConnecte.actif(principal), id);
        return ResponseEntity.noContent().build();
    }

    @PreAuthorize("isAuthenticated()")
    @PutMapping("/classroom/modules/{id}/ressources/ordre")
    public ClassroomReponse ordonnerRessources(Principal principal, @PathVariable Long id,
            @Valid @RequestBody OrdreRequete ordre) {
        return serviceClassroom.ordonnerRessources(utilisateurConnecte.actif(principal), id, ordre.ids());
    }

    @PreAuthorize("isAuthenticated()")
    @PostMapping(value = "/classroom/modules/{id}/ressources", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<RessourceDetailReponse> ajouterRessource(Principal principal, @PathVariable Long id,
            @Valid @RequestBody RessourceRequete requete) {
        return cree(serviceClassroom.ajouterRessource(utilisateurConnecte.actif(principal), id, requete, null));
    }

    /** Ressource avec fichier : partie « ressource » (JSON) et partie « pdf ». */
    @PreAuthorize("isAuthenticated()")
    @PostMapping(value = "/classroom/modules/{id}/ressources", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<RessourceDetailReponse> ajouterRessourceAvecPdf(Principal principal, @PathVariable Long id,
            @Valid @RequestPart("ressource") RessourceRequete requete,
            @RequestPart(value = "pdf", required = false) MultipartFile pdf) {
        return cree(serviceClassroom.ajouterRessource(utilisateurConnecte.actif(principal), id, requete, pdf));
    }

    @PreAuthorize("isAuthenticated()")
    @PutMapping(value = "/ressources/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public RessourceDetailReponse modifierRessource(Principal principal, @PathVariable Long id,
            @Valid @RequestBody RessourceRequete requete) {
        return serviceClassroom.modifierRessource(utilisateurConnecte.actif(principal), id, requete, null);
    }

    @PreAuthorize("isAuthenticated()")
    @PutMapping(value = "/ressources/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public RessourceDetailReponse modifierRessourceAvecPdf(Principal principal, @PathVariable Long id,
            @Valid @RequestPart("ressource") RessourceRequete requete,
            @RequestPart(value = "pdf", required = false) MultipartFile pdf) {
        return serviceClassroom.modifierRessource(utilisateurConnecte.actif(principal), id, requete, pdf);
    }

    @PreAuthorize("isAuthenticated()")
    @DeleteMapping("/ressources/{id}")
    public ResponseEntity<Void> supprimerRessource(Principal principal, @PathVariable Long id) {
        serviceClassroom.supprimerRessource(utilisateurConnecte.actif(principal), id);
        return ResponseEntity.noContent().build();
    }

    private static ResponseEntity<RessourceDetailReponse> cree(RessourceDetailReponse ressource) {
        return ResponseEntity.created(URI.create("/ressources/" + ressource.id())).body(ressource);
    }
}
