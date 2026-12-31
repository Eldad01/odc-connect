package com.odc.backend.dto;

/** Une option du sondage ; votes et pourcentage sont null tant que les résultats sont cachés. */
public record OptionSondageReponse(Long id, String libelle, Long votes, Integer pourcentage) {
}
