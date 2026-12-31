package com.odc.backend.dto;

import com.odc.backend.entite.TypeRessource;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Ajout ou modification d'une ressource. VIDEO et LIEN : url https obligatoire.
 * PDF : le fichier (partie « pdf » du multipart) est obligatoire à l'ajout.
 * dureeMinutes ne sert qu'aux vidéos, pages qu'aux PDF. Le type ne change pas.
 */
public record RessourceRequete(

        @NotNull(message = "Le type est obligatoire (VIDEO, PDF ou LIEN).")
        TypeRessource type,

        @NotBlank(message = "Le titre est obligatoire.")
        @Size(max = 150, message = "Le titre ne doit pas dépasser 150 caractères.")
        String titre,

        @Size(max = 2000, message = "La description ne doit pas dépasser 2 000 caractères.")
        String description,

        @Size(max = 500, message = "L'adresse ne doit pas dépasser 500 caractères.")
        String url,

        @Min(value = 1, message = "La durée doit être d'au moins 1 minute.")
        Integer dureeMinutes,

        @Min(value = 1, message = "Le nombre de pages doit être d'au moins 1.")
        Integer pages) {
}
