package com.odc.backend.dto;

import com.odc.backend.entite.StatutDemande;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Corps de PATCH /demandes-adhesion/{id} : ACCEPTEE ou REFUSEE, et un motif facultatif pour un refus. */
public record DecisionAdhesionRequete(
        @NotNull(message = "La décision est obligatoire (ACCEPTEE ou REFUSEE).") StatutDemande decision,
        @Size(max = 500, message = "Le motif ne doit pas dépasser 500 caractères.") String motif) {
}
