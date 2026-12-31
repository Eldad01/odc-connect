package com.odc.backend.dto;

import jakarta.validation.constraints.Size;

/** Légende d'une photo de groupe : 150 caractères au plus ; vide l'efface. */
public record LegendeRequete(

        @Size(max = 150, message = "La légende ne doit pas dépasser 150 caractères.")
        String legende) {
}
