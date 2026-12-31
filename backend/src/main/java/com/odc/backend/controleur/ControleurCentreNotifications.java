package com.odc.backend.controleur;

import java.security.Principal;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.odc.backend.dto.NombreReponse;
import com.odc.backend.dto.NotificationUtilisateurReponse;
import com.odc.backend.dto.PreferencesNotificationReponse;
import com.odc.backend.dto.PreferencesNotificationRequete;
import com.odc.backend.entite.CategorieNotification;
import com.odc.backend.service.ServiceCentreNotifications;
import com.odc.backend.service.ServicePreferencesNotification;
import com.odc.backend.service.ServiceUtilisateurConnecte;

/**
 * Notifications de tout utilisateur connecté (ADMIN et PARTICIPANT) :
 * GET /notifications, GET /notifications/non-lues,
 * PATCH /notifications/{id}/lue, POST /notifications/tout-lire.
 * L'ancien historique /moi/notifications reste inchangé (ControleurNotifications).
 */
@RestController
@RequestMapping("/notifications")
public class ControleurCentreNotifications {

    private final ServiceCentreNotifications serviceCentreNotifications;
    private final ServiceUtilisateurConnecte utilisateurConnecte;
    private final ServicePreferencesNotification servicePreferences;

    public ControleurCentreNotifications(ServiceCentreNotifications serviceCentreNotifications,
            ServiceUtilisateurConnecte utilisateurConnecte, ServicePreferencesNotification servicePreferences) {
        this.serviceCentreNotifications = serviceCentreNotifications;
        this.utilisateurConnecte = utilisateurConnecte;
        this.servicePreferences = servicePreferences;
    }

    /**
     * Ses notifications, paginées, la plus récente d'abord ; nonLues=true pour les
     * seules non lues ; categorie=COMMENTAIRES|MENTIONS|MESSAGES|EVENEMENTS.
     */
    @PreAuthorize("isAuthenticated()")
    @GetMapping
    public Page<NotificationUtilisateurReponse> lister(Principal principal,
            @RequestParam(defaultValue = "false") boolean nonLues,
            @RequestParam(required = false) CategorieNotification categorie,
            @PageableDefault(size = 20) Pageable pageable) {
        return serviceCentreNotifications.lister(utilisateurConnecte.actif(principal), nonLues, categorie, pageable);
    }

    /** Toutes ses préférences de notification (écrans D15 et D08). */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/preferences")
    public PreferencesNotificationReponse preferences(Principal principal) {
        return servicePreferences.lire(utilisateurConnecte.actif(principal));
    }

    /** Change les préférences envoyées (les autres restent). */
    @PreAuthorize("isAuthenticated()")
    @PatchMapping("/preferences")
    public PreferencesNotificationReponse modifierPreferences(Principal principal,
            @RequestBody PreferencesNotificationRequete requete) {
        return servicePreferences.modifier(utilisateurConnecte.actif(principal), requete);
    }

    /** Nombre de notifications non lues. */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/non-lues")
    public NombreReponse compterNonLues(Principal principal) {
        return new NombreReponse(serviceCentreNotifications.compterNonLues(utilisateurConnecte.actif(principal)));
    }

    /** Marque une notification lue. */
    @PreAuthorize("isAuthenticated()")
    @PatchMapping("/{id}/lue")
    public NotificationUtilisateurReponse marquerLue(Principal principal, @PathVariable Long id) {
        return serviceCentreNotifications.marquerLue(utilisateurConnecte.actif(principal), id);
    }

    /** Marque toutes ses notifications lues ; renvoie combien l'ont été. */
    @PreAuthorize("isAuthenticated()")
    @PostMapping("/tout-lire")
    public NombreReponse toutLire(Principal principal) {
        return new NombreReponse(serviceCentreNotifications.toutMarquerLu(utilisateurConnecte.actif(principal)));
    }
}
