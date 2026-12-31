package com.odc.backend.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Vidéo de présentation d'un groupe (PUT /groupes/{id}/video) : lien https
 * obligatoire, durée facultative en minutes, auteur facultatif (un membre du groupe).
 */
public record VideoGroupeRequete(

        @NotBlank(message = "Le lien de la vidéo est obligatoire.")
        @Size(max = 500, message = "Le lien de la vidéo ne doit pas dépasser 500 caractères.")
        String url,

        @Min(value = 1, message = "La durée de la vidéo doit être comprise entre 1 et 1 440 minutes.")
        @Max(value = 1440, message = "La durée de la vidéo doit être comprise entre 1 et 1 440 minutes.")
        Integer dureeMinutes,

        Long auteurId) {
}
