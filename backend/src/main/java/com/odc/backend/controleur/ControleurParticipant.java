package com.odc.backend.controleur;

import java.net.URI;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.odc.backend.dto.ParticipantCreationRequete;
import com.odc.backend.dto.ParticipantReponse;
import com.odc.backend.dto.ParticipantStatutRequete;
import com.odc.backend.dto.ResultatImportationParticipants;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.service.ServiceComptesParticipants;
import com.odc.backend.service.ServiceImportationParticipants;
import com.odc.backend.service.ServiceParticipant;
import com.odc.backend.service.ServiceParticipant.ResultatInscription;

import jakarta.validation.Valid;

/**
 * Endpoints /participants (US 01).
 * Inscription, liste paginée, importation, changement de statut, renvoi de
 * l'invitation et réinitialisation du mot de passe par l'administrateur. Les
 * droits ADMIN seront appliqués par la configuration de sécurité (partie
 * d'Isabel).
 */
@RestController
@RequestMapping("/participants")
public class ControleurParticipant {

    private final ServiceParticipant serviceParticipant;
    private final ServiceComptesParticipants serviceComptesParticipants;
    private final ServiceImportationParticipants serviceImportationParticipants;

    public ControleurParticipant(ServiceParticipant serviceParticipant,
            ServiceComptesParticipants serviceComptesParticipants,
            ServiceImportationParticipants serviceImportationParticipants) {
        this.serviceParticipant = serviceParticipant;
        this.serviceComptesParticipants = serviceComptesParticipants;
        this.serviceImportationParticipants = serviceImportationParticipants;
    }

    /** Liste paginée (20 par défaut), filtres facultatifs formationId et statut. */
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping
    public Page<ParticipantReponse> lister(
            @RequestParam(required = false) Long formationId,
            @RequestParam(required = false) StatutCompte statut,
            @PageableDefault(size = 20) Pageable pageable) {
        return serviceParticipant.lister(formationId, statut, pageable);
    }

    /**
     * Inscrire un participant (cinq champs obligatoires). Nouveau compte : 201.
     * Adresse déjà connue, formation nouvelle : 200 avec un parcours ajouté.
     * Déjà inscrit dans cette formation : 409 (RG 17).
     */
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping
    public ResponseEntity<ParticipantReponse> inscrire(@Valid @RequestBody ParticipantCreationRequete requete) {
        ResultatInscription resultat = serviceParticipant.inscrire(requete);
        if (resultat.nouveauCompte()) {
            return ResponseEntity.created(URI.create("/participants/" + resultat.participant().id()))
                    .body(resultat.participant());
        }
        return ResponseEntity.ok(resultat.participant());
    }

    /** Importer un fichier CSV ou XLSX (10 Mo maximum), lots de 200 lignes. */
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping(value = "/importation", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResultatImportationParticipants importer(@RequestPart("fichier") MultipartFile fichier) {
        return serviceImportationParticipants.importer(fichier);
    }

    /** Passer un participant à ACTIF ou SUSPENDU_INACTIF. */
    @PreAuthorize("hasRole('ADMIN')")
    @PatchMapping("/{id}/statut")
    public ParticipantReponse changerStatut(@PathVariable Long id,
            @Valid @RequestBody ParticipantStatutRequete requete) {
        return serviceComptesParticipants.changerStatut(id, requete.statut());
    }

    /** Envoyer au participant un lien de réinitialisation de son mot de passe. */
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/{id}/reinitialisation-mot-de-passe")
    public ResponseEntity<Void> reinitialiserMotDePasse(@PathVariable Long id) {
        serviceComptesParticipants.reinitialiserMotDePasse(id);
        return ResponseEntity.noContent().build();
    }

    /** Renvoyer l'invitation d'un compte encore en attente d'activation. */
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/{id}/invitation")
    public ResponseEntity<Void> renvoyerInvitation(@PathVariable Long id) {
        serviceComptesParticipants.renvoyerInvitation(id);
        return ResponseEntity.noContent().build();
    }
}
