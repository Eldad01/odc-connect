package com.odc.backend.dto;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Sondage joint à une nouvelle publication : 2 à 5 options, ouvert 3, 7 ou 14 jours. */
public record SondageRequete(

        @NotBlank(message = "La question du sondage est obligatoire.")
        @Size(max = 200, message = "La question ne doit pas dépasser 200 caractères.")
        String question,

        @NotNull(message = "Les options du sondage sont obligatoires.")
        @Size(min = 2, max = 5, message = "Un sondage a 2 à 5 options.")
        List<@NotBlank(message = "Une option ne peut pas être vide.")
        @Size(max = 100, message = "Une option ne doit pas dépasser 100 caractères.") String> options,

        @NotNull(message = "La durée du sondage est obligatoire (3, 7 ou 14 jours).")
        Integer dureeJours) {
}
