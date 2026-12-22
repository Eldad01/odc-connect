package com.odc.backend.controleur;

import java.net.URI;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.odc.backend.dto.ParticipantCreationRequete;
import com.odc.backend.dto.ParticipantReponse;
import com.odc.backend.dto.ParticipantStatutRequete;
import com.odc.backend.service.ServiceComptesParticipants;
import com.odc.backend.service.ServiceParticipant;
import com.odc.backend.service.ServiceParticipant.ResultatInscription;

import jakarta.validation.Valid;

/**
 * Endpoints /participants (US 01).
 * Inscription, changement de statut, renvoi de l'invitation et réinitialisation
 * du mot de passe par l'administrateur. Les droits ADMIN seront appliqués par
 * la configuration de sécurité (partie d'Isabel).
 */
@RestController
@RequestMapping("/participants")
public class ControleurParticipant {

    private final ServiceParticipant serviceParticipant;
    private final ServiceComptesParticipants serviceComptesParticipants;

    public ControleurParticipant(ServiceParticipant serviceParticipant,
            ServiceComptesParticipants serviceComptesParticipants) {
        this.serviceParticipant = serviceParticipant;
        this.serviceComptesParticipants = serviceComptesParticipants;
    }

    /**
     * Inscrire un participant (cinq champs obligatoires). Nouveau compte : 201.
     * Adresse déjà connue, formation nouvelle : 200 avec un parcours ajouté.
     * Déjà inscrit dans cette formation : 409 (RG 17).
     */
    @PostMapping
    public ResponseEntity<ParticipantReponse> inscrire(@Valid @RequestBody ParticipantCreationRequete requete) {
        ResultatInscription resultat = serviceParticipant.inscrire(requete);
        if (resultat.nouveauCompte()) {
            return ResponseEntity.created(URI.create("/participants/" + resultat.participant().id()))
                    .body(resultat.participant());
        }
        return ResponseEntity.ok(resultat.participant());
    }

    /** Passer un participant à ACTIF ou SUSPENDU_INACTIF. */
    @PatchMapping("/{id}/statut")
    public ParticipantReponse changerStatut(@PathVariable Long id,
            @Valid @RequestBody ParticipantStatutRequete requete) {
        return serviceComptesParticipants.changerStatut(id, requete.statut());
    }

    /** Envoyer au participant un lien de réinitialisation de son mot de passe. */
    @PostMapping("/{id}/reinitialisation-mot-de-passe")
    public ResponseEntity<Void> reinitialiserMotDePasse(@PathVariable Long id) {
        serviceComptesParticipants.reinitialiserMotDePasse(id);
        return ResponseEntity.noContent().build();
    }

    /** Renvoyer l'invitation d'un compte encore en attente d'activation. */
    @PostMapping("/{id}/invitation")
    public ResponseEntity<Void> renvoyerInvitation(@PathVariable Long id) {
        serviceComptesParticipants.renvoyerInvitation(id);
        return ResponseEntity.noContent().build();
    }
}
