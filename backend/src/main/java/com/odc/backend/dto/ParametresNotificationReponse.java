package com.odc.backend.dto;

/** Réglages de notification d'un participant (US 05, point I 4). */
public record ParametresNotificationReponse(boolean notificationsActives, boolean rappelsActifs) {
}