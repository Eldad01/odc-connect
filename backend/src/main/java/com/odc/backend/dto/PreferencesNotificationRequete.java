package com.odc.backend.dto;

/** PATCH /notifications/preferences : seuls les champs envoyés (non null) changent. */
public record PreferencesNotificationRequete(Boolean offres, Boolean rappelsOffres, Boolean commentaires,
        Boolean mentions, Boolean messagesPrives, Boolean evenements, Boolean publicationsGroupes,
        Boolean confirmationLecture) {
}
