package com.odc.backend.dto;

import jakarta.validation.constraints.NotNull;

/** Corps de POST /messagerie/conversations/{id}/messages : 1 à 2000 caractères après suppression des espaces autour. */
public record MessageRequete(@NotNull(message = "Le contenu du message est obligatoire.") String contenu) {
}
