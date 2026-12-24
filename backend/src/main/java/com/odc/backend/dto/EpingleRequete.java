package com.odc.backend.dto;

import jakarta.validation.constraints.NotNull;

/** Corps de PATCH /messagerie/messages/{id}/epingle. */
public record EpingleRequete(@NotNull(message = "Le champ epingle est obligatoire.") Boolean epingle) {
}
