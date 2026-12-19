package com.odc.backend.dto;

import java.time.LocalDateTime;

import com.odc.backend.entite.TypeNotification;

/** Une notification de l'historique « Mes notifications » (US 05). */
public record NotificationReponse(Long id, TypeNotification type, LocalDateTime dateEnvoi, Long offreId,
        String titreOffre) {
}