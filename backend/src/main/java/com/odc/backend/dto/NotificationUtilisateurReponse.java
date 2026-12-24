package com.odc.backend.dto;

import java.time.LocalDateTime;

import com.odc.backend.entite.TypeNotification;

/**
 * Une notification de GET /notifications. Pour une offre : offreId et
 * titreOffre ; pour la messagerie : la personne liée et, pour un message, la
 * conversation. Les champs sans objet valent null.
 */
public record NotificationUtilisateurReponse(Long id, TypeNotification type, boolean lue,
        LocalDateTime dateEnvoi, Long offreId, String titreOffre, PersonneReponse personne,
        Long conversationId) {
}
