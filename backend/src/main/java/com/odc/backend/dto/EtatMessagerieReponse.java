package com.odc.backend.dto;

/**
 * État de la messagerie de l'utilisateur connecté (badges). La version change
 * dès que quelque chose change pour lui (nouveau message, lecture,
 * notification, conversation) ; elle est aussi renvoyée dans l'en-tête ETag.
 */
public record EtatMessagerieReponse(String version, long messagesNonLus, long notificationsNonLues) {
}
