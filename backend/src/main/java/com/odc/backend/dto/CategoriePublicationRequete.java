package com.odc.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Ajout ou modification d'une catégorie de publication (ADMIN). */
public record CategoriePublicationRequete(

        @NotBlank(message = "Le libellé est obligatoire.")
        @Size(max = 60, message = "Le libellé ne doit pas dépasser 60 caractères.")
        String libelle,

        Integer ordre,

        Boolean reserveeAdmin) {
}
