package com.odc.backend.dto;

import jakarta.validation.constraints.NotNull;

/** Corps de POST /messagerie/conversations/{id}/lecture. */
public record LectureRequete(
        @NotNull(message = "L'identifiant du dernier message lu est obligatoire.") Long dernierMessageId) {
}
