package com.odc.backend.dto;

import java.util.List;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

/** Nouvel ordre : la liste complète des identifiants, dans l'ordre voulu. */
public record OrdreRequete(@NotEmpty(message = "La liste des identifiants est obligatoire.") List<@NotNull Long> ids) {
}
