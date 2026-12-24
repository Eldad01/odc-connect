package com.odc.backend.dto;

import com.odc.backend.entite.StatutVerification;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Décision de l'administrateur sur une période déclarée (US 10, RG 13) :
 * VALIDE, ou REFUSE avec un motif obligatoire.
 */
public record VerificationPeriodeRequete(

        @NotNull(message = "La vérification est obligatoire.")
        StatutVerification verification,

        @Size(max = 500, message = "Le motif du refus ne doit pas dépasser 500 caractères.")
        String motifRefus) {
}
