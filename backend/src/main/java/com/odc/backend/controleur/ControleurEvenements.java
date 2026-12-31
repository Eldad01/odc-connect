package com.odc.backend.controleur;

import java.net.URI;
import java.security.Principal;
import java.time.YearMonth;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.odc.backend.dto.EvenementDetailReponse;
import com.odc.backend.dto.EvenementReponse;
import com.odc.backend.dto.EvenementRequete;
import com.odc.backend.service.ServiceEvenements;
import com.odc.backend.service.ServiceEvenements.ResultatInscription;
import com.odc.backend.service.ServiceUtilisateurConnecte;

import jakarta.validation.Valid;

/**
 * Événements : lecture et inscription pour tout utilisateur connecté (seulement
 * les événements qu'il peut voir), gestion par l'administrateur.
 */
@RestController
@RequestMapping("/evenements")
public class ControleurEvenements {

    private final ServiceEvenements serviceEvenements;
    private final ServiceUtilisateurConnecte utilisateurConnecte;

    public ControleurEvenements(ServiceEvenements serviceEvenements, ServiceUtilisateurConnecte utilisateurConnecte) {
        this.serviceEvenements = serviceEvenements;
        this.utilisateurConnecte = utilisateurConnecte;
    }

    /** Événements du mois (mois=AAAA-MM, mois en cours par défaut), filtre groupe facultatif. */
    @PreAuthorize("isAuthenticated()")
    @GetMapping
    public List<EvenementReponse> duMois(Principal principal,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth mois,
            @RequestParam(required = false) Long groupe) {
        return serviceEvenements.duMois(utilisateurConnecte.actif(principal), mois, groupe);
    }

    /** Prochains événements pas encore finis, le plus proche d'abord (limite : 3 par défaut, 20 au plus). */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/a-venir")
    public List<EvenementReponse> aVenir(Principal principal,
            @RequestParam(required = false) Long groupe,
            @RequestParam(defaultValue = "3") int limite) {
        return serviceEvenements.aVenir(utilisateurConnecte.actif(principal), groupe, limite);
    }

    @PreAuthorize("isAuthenticated()")
    @GetMapping("/{id}")
    public EvenementDetailReponse detail(Principal principal, @PathVariable Long id) {
        return serviceEvenements.detail(utilisateurConnecte.actif(principal), id);
    }

    /** « Je m'inscris » : 201 à la première inscription, 200 si j'étais déjà inscrit. */
    @PreAuthorize("isAuthenticated()")
    @PostMapping("/{id}/inscription")
    public ResponseEntity<EvenementDetailReponse> inscrire(Principal principal, @PathVariable Long id) {
        ResultatInscription resultat = serviceEvenements.inscrire(utilisateurConnecte.actif(principal), id);
        return ResponseEntity.status(resultat.nouvelle() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(resultat.evenement());
    }

    @PreAuthorize("isAuthenticated()")
    @DeleteMapping("/{id}/inscription")
    public ResponseEntity<Void> desinscrire(Principal principal, @PathVariable Long id) {
        serviceEvenements.desinscrire(utilisateurConnecte.actif(principal), id);
        return ResponseEntity.noContent().build();
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping
    public ResponseEntity<EvenementDetailReponse> creer(Principal principal,
            @Valid @RequestBody EvenementRequete requete) {
        EvenementDetailReponse cree = serviceEvenements.creer(utilisateurConnecte.administrateurActif(principal),
                requete);
        return ResponseEntity.created(URI.create("/evenements/" + cree.id())).body(cree);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping("/{id}")
    public EvenementDetailReponse modifier(Principal principal, @PathVariable Long id,
            @Valid @RequestBody EvenementRequete requete) {
        return serviceEvenements.modifier(utilisateurConnecte.administrateurActif(principal), id, requete);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> supprimer(Principal principal, @PathVariable Long id) {
        utilisateurConnecte.administrateurActif(principal);
        serviceEvenements.supprimer(utilisateurConnecte.administrateurActif(principal), id);
        return ResponseEntity.noContent().build();
    }
}
