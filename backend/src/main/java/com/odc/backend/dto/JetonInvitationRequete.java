package com.odc.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Le jeton d'un lien d'invitation, toujours dans le corps de la requête (jamais dans l'adresse). */
public record JetonInvitationRequete(
        @NotBlank(message = "Le jeton est obligatoire.") @Size(max = 200, message = "Jeton invalide.") String jeton) {
}
