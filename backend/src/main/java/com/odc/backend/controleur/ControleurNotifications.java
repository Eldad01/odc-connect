package com.odc.backend.controleur;

import java.security.Principal;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.odc.backend.dto.NotificationReponse;
import com.odc.backend.dto.ParametresNotificationReponse;
import com.odc.backend.dto.ParametresNotificationRequete;
import com.odc.backend.service.ServiceNotification;
import com.odc.backend.service.ServiceUtilisateurConnecte;

/**
 * Notifications du participant connecté (US 05).
 * GET /moi/notifications, GET et PATCH /moi/parametres-notification.
 * Les droits PARTICIPANT sur /moi/** seront aussi appliqués par la sécurité
 * d'Isabel.
 */
@RestController
public class ControleurNotifications {

    private final ServiceNotification serviceNotification;
    private final ServiceUtilisateurConnecte utilisateurConnecte;

    public ControleurNotifications(ServiceNotification serviceNotification,
            ServiceUtilisateurConnecte utilisateurConnecte) {
        this.serviceNotification = serviceNotification;
        this.utilisateurConnecte = utilisateurConnecte;
    }

    /** Historique paginé, la notification la plus récente d'abord. */
    @PreAuthorize("hasRole('PARTICIPANT')")
    @GetMapping("/moi/notifications")
    public Page<NotificationReponse> lister(Principal principal,
            @PageableDefault(size = 20) Pageable pageable) {
        Long participantId = utilisateurConnecte.participant(principal).getId();
        return serviceNotification.listerPourParticipant(participantId, pageable);
    }

    /** Les deux réglages : nouvelles offres et rappels. */
    @PreAuthorize("hasRole('PARTICIPANT')")
    @GetMapping("/moi/parametres-notification")
    public ParametresNotificationReponse lireParametres(Principal principal) {
        Long participantId = utilisateurConnecte.participant(principal).getId();
        return serviceNotification.lireParametres(participantId);
    }

    /** Modifie un réglage ou les deux ; un champ absent ne change pas. */
    @PreAuthorize("hasRole('PARTICIPANT')")
    @PatchMapping("/moi/parametres-notification")
    public ParametresNotificationReponse modifierParametres(Principal principal,
            @RequestBody ParametresNotificationRequete requete) {
        Long participantId = utilisateurConnecte.participant(principal).getId();
        return serviceNotification.modifierParametres(participantId, requete);
    }
}