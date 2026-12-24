package com.odc.backend.controleur;

import java.security.Principal;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.odc.backend.dto.EpingleRequete;
import com.odc.backend.dto.MessageConversationReponse;
import com.odc.backend.service.ServiceMessages;
import com.odc.backend.service.ServiceUtilisateurConnecte;

import jakarta.validation.Valid;

/** Modération de la messagerie par l'ADMIN : épingler et supprimer un message. */
@RestController
@RequestMapping("/messagerie/messages")
public class ControleurModerationMessages {

    private final ServiceMessages serviceMessages;
    private final ServiceUtilisateurConnecte utilisateurConnecte;

    public ControleurModerationMessages(ServiceMessages serviceMessages,
            ServiceUtilisateurConnecte utilisateurConnecte) {
        this.serviceMessages = serviceMessages;
        this.utilisateurConnecte = utilisateurConnecte;
    }

    /** Épingle ou détache un message de groupe. */
    @PreAuthorize("hasRole('ADMIN')")
    @PatchMapping("/{id}/epingle")
    public MessageConversationReponse epingler(Principal principal, @PathVariable Long id,
            @Valid @RequestBody EpingleRequete requete) {
        return serviceMessages.epingler(utilisateurConnecte.administrateurActif(principal), id, requete.epingle());
    }

    /** Marque un message supprimé ; 204. */
    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> supprimer(Principal principal, @PathVariable Long id) {
        serviceMessages.supprimer(utilisateurConnecte.administrateurActif(principal), id);
        return ResponseEntity.noContent().build();
    }
}
