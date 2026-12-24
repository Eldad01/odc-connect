package com.odc.backend.dto;

import com.odc.backend.entite.StatutDemande;

import jakarta.validation.constraints.NotNull;

/** Corps de PATCH /messagerie/demandes/{id} : ACCEPTEE ou REFUSEE. */
public record ReponseDemandeRequete(
        @NotNull(message = "La décision est obligatoire (ACCEPTEE ou REFUSEE).") StatutDemande decision) {
}
