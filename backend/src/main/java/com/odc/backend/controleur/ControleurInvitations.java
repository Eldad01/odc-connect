package com.odc.backend.controleur;

import java.security.Principal;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.odc.backend.dto.InscriptionInvitationRequete;
import com.odc.backend.dto.JetonAccesReponse;
import com.odc.backend.dto.JetonInvitationRequete;
import com.odc.backend.dto.LienInvitationCreeReponse;
import com.odc.backend.dto.LienInvitationReponse;
import com.odc.backend.dto.LienInvitationRequete;
import com.odc.backend.dto.RejoindreGroupeReponse;
import com.odc.backend.dto.VerificationInvitationReponse;
import com.odc.backend.entite.EtatLienInvitation;
import com.odc.backend.service.ServiceInvitations;
import com.odc.backend.service.ServiceUtilisateurConnecte;

import jakarta.validation.Valid;

/**
 * Liens d'invitation : gestion par l'administrateur, vérification et inscription
 * publiques (jeton toujours dans le corps), et « rejoindre » pour un compte connecté.
 */
@RestController
@RequestMapping("/invitations")
public class ControleurInvitations {

    private final ServiceInvitations serviceInvitations;
    private final ServiceUtilisateurConnecte utilisateurConnecte;

    public ControleurInvitations(ServiceInvitations serviceInvitations, ServiceUtilisateurConnecte utilisateurConnecte) {
        this.serviceInvitations = serviceInvitations;
        this.utilisateurConnecte = utilisateurConnecte;
    }

    /** Crée un lien ; le lien complet n'est renvoyé qu'ici, une seule fois. */
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/liens")
    public ResponseEntity<LienInvitationCreeReponse> creer(Principal principal,
            @Valid @RequestBody LienInvitationRequete requete) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(serviceInvitations.creer(utilisateurConnecte.administrateurActif(principal), requete));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/liens")
    public Page<LienInvitationReponse> lister(Principal principal,
            @RequestParam(required = false) EtatLienInvitation etat, @PageableDefault(size = 20) Pageable pageable) {
        utilisateurConnecte.administrateurActif(principal);
        return serviceInvitations.lister(etat, pageable);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/liens/{id}/revocation")
    public LienInvitationReponse revoquer(Principal principal, @PathVariable Long id) {
        utilisateurConnecte.administrateurActif(principal);
        return serviceInvitations.revoquer(id);
    }

    /** Public : ce que montre la page d'inscription (404 inconnu, 410 expiré, révoqué ou épuisé). */
    @PostMapping("/verification")
    public VerificationInvitationReponse verifier(@Valid @RequestBody JetonInvitationRequete requete) {
        return serviceInvitations.verifier(requete.jeton());
    }

    /** Public : crée le compte et connecte la personne (même réponse et même cookie que /auth/connexion). */
    @PostMapping("/inscription")
    public ResponseEntity<JetonAccesReponse> inscrire(@Valid @RequestBody InscriptionInvitationRequete requete) {
        return ControleurAuthentification.reponseSession(serviceInvitations.inscrire(requete), HttpStatus.CREATED);
    }

    /** Connecté : rejoindre le groupe d'un lien ; déjà membre : 200 sans doublon. */
    @PreAuthorize("isAuthenticated()")
    @PostMapping("/rejoindre")
    public RejoindreGroupeReponse rejoindre(Principal principal, @Valid @RequestBody JetonInvitationRequete requete) {
        return serviceInvitations.rejoindre(utilisateurConnecte.actif(principal), requete.jeton());
    }
}
