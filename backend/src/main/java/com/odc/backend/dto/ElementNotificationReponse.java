package com.odc.backend.dto;

/** Publication ou commentaire concerné par une notification : identifiant et extrait (120 caractères au plus). */
public record ElementNotificationReponse(Long id, String extrait) {
}
