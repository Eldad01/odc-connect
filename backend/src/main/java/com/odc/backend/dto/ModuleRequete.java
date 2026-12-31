package com.odc.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Ajout ou renommage d'un module Classroom. */
public record ModuleRequete(

        @NotBlank(message = "Le titre du module est obligatoire.")
        @Size(max = 150, message = "Le titre ne doit pas dépasser 150 caractères.")
        String titre) {
}
