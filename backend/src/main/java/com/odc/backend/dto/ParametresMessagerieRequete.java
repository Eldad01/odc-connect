package com.odc.backend.dto;

import jakarta.validation.constraints.NotNull;

/** Corps de PATCH /messagerie/parametres. */
public record ParametresMessagerieRequete(
        @NotNull(message = "Le champ confirmationLecture est obligatoire.") Boolean confirmationLecture) {
}
