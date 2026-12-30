package com.odc.backend.dto;

import jakarta.validation.constraints.Size;

/**
 * Modification de mon profil (PATCH /moi/profil). Un champ absent ou null ne
 * change pas ; une chaîne vide (ou faite d'espaces) efface le champ. Le
 * téléphone est vérifié par ServiceProfil, après suppression des espaces.
 */
public record ProfilRequete(

        @Size(max = 500, message = "La bio ne doit pas dépasser 500 caractères.")
        String bio,

        @Size(max = 100, message = "La ville ne doit pas dépasser 100 caractères.")
        String ville,

        @Size(max = 100, message = "Le pays ne doit pas dépasser 100 caractères.")
        String pays,

        String telephone) {
}
