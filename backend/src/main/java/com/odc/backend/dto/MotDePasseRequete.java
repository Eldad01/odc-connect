package com.odc.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Données reçues pour créer un mot de passe : activation du compte (US 01)
 * ou nouveau mot de passe après un oubli (US 07).
 *
 * @param jeton      le jeton reçu dans le lien de l'e-mail (paramètre token)
 * @param motDePasse le nouveau mot de passe : 8 caractères au moins (section 4.2) ;
 *                   72 au plus, limite de BCrypt
 */
public record MotDePasseRequete(

        @NotBlank(message = "Le lien est incomplet : le jeton est obligatoire.")
        String jeton,

        @NotBlank(message = "Le mot de passe est obligatoire.")
        @Size(min = 8, max = 72, message = "Le mot de passe doit contenir entre 8 et 72 caractères.")
        String motDePasse) {
}
