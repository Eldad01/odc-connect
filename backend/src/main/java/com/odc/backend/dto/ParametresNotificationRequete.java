package com.odc.backend.dto;

/** Modification partielle (PATCH) : un champ vide (null) ne change pas. */
public record ParametresNotificationRequete(Boolean notificationsActives, Boolean rappelsActifs) {
}