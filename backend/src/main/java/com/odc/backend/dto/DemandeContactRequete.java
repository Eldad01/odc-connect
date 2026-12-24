package com.odc.backend.dto;

import jakarta.validation.constraints.NotNull;

/** Corps de POST /messagerie/demandes. */
public record DemandeContactRequete(
        @NotNull(message = "L'identifiant du destinataire est obligatoire.") Long destinataireId) {
}
