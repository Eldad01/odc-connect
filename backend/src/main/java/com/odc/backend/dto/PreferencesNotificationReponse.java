package com.odc.backend.dto;

/**
 * Toutes les préférences de notification (écrans D15 et D08), en une réponse.
 * offres et rappelsOffres sont les réglages de /moi/parametres-notification
 * (notificationsActives et rappelsActifs) ; confirmationLecture est celui de
 * /messagerie/parametres.
 */
public record PreferencesNotificationReponse(boolean offres, boolean rappelsOffres, boolean commentaires,
        boolean mentions, boolean messagesPrives, boolean evenements, boolean publicationsGroupes,
        boolean confirmationLecture) {
}
