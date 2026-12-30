package com.odc.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Données reçues pour créer ou modifier un groupe (POST et PUT /groupes). */
public record GroupeRequete(

        @NotNull(message = "La formation est obligatoire.")
        Long formationId,

        @NotBlank(message = "L'intitulé est obligatoire.")
        @Size(max = 150, message = "L'intitulé ne doit pas dépasser 150 caractères.")
        String intitule,

        @Size(max = 1000, message = "La description ne doit pas dépasser 1 000 caractères.")
        String description) {
}
