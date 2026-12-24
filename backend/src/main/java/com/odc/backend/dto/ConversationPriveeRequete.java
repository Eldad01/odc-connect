package com.odc.backend.dto;

import jakarta.validation.constraints.NotNull;

/** Corps de POST /messagerie/conversations/privees. */
public record ConversationPriveeRequete(
        @NotNull(message = "L'identifiant de la personne est obligatoire.") Long utilisateurId) {
}
