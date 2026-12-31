package com.odc.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Création ou modification du parcours Classroom d'un groupe. */
public record ParcoursRequete(

        @NotBlank(message = "Le titre du parcours est obligatoire.")
        @Size(max = 150, message = "Le titre ne doit pas dépasser 150 caractères.")
        String titre,

        @Size(max = 2000, message = "La description ne doit pas dépasser 2 000 caractères.")
        String description) {
}
