package com.odc.backend.dto;

import jakarta.validation.constraints.NotNull;

/** Vote à un sondage : l'option choisie. */
public record VoteRequete(@NotNull(message = "L'option est obligatoire.") Long optionId) {
}
