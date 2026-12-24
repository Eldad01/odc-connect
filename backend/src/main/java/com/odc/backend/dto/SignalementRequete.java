package com.odc.backend.dto;

import jakarta.validation.constraints.NotBlank;

/** Corps de POST /signalements : exactement une cible (messageId ou membreId) et un motif de 500 caractères au plus. */
public record SignalementRequete(Long messageId, Long membreId,
        @NotBlank(message = "Le motif est obligatoire.") String motif) {
}
