package com.odc.backend.dto;

import java.time.LocalDateTime;

import com.odc.backend.entite.StatutSignalement;

/**
 * Un signalement, sans adresse e-mail. Cible MESSAGE : messageId,
 * conversationId, extraitMessage et auteurMessage ; cible MEMBRE : membre. Les
 * champs sans objet valent null.
 */
public record SignalementReponse(Long id, PersonneReponse auteur, CibleSignalement cible, Long messageId,
        Long conversationId, String extraitMessage, PersonneReponse auteurMessage, PersonneReponse membre,
        String motif, StatutSignalement statut, LocalDateTime dateSignalement, PersonneReponse traitePar,
        LocalDateTime dateTraitement) {
}
