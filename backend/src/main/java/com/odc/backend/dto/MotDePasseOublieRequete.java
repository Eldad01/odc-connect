package com.odc.backend.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/** Adresse saisie sur la page « Mot de passe oublié » (US 07). */
public record MotDePasseOublieRequete(

        @NotBlank(message = "L'adresse e-mail est obligatoire.")
        @Email(message = "L'adresse e-mail n'est pas valide.")
        String email) {
}
