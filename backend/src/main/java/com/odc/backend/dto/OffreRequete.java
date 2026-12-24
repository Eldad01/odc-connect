package com.odc.backend.dto;

import java.time.LocalDateTime;
import java.util.Set;

import com.odc.backend.entite.TypeOffre;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** Données reçues pour publier ou remplacer une offre. */
public record OffreRequete(

        @NotBlank(message = "Le titre est obligatoire.")
        @Size(max = 200, message = "Le titre ne doit pas dépasser 200 caractères.")
        String titre,

        @NotBlank(message = "L'organisation est obligatoire.")
        @Size(max = 200, message = "L'organisation ne doit pas dépasser 200 caractères.")
        String organisation,

        @NotNull(message = "Le type d'offre est obligatoire.")
        TypeOffre typeContrat,

        @NotBlank(message = "La description est obligatoire.")
        @Size(max = 10000, message = "La description ne doit pas dépasser 10 000 caractères.")
        String description,

        @NotBlank(message = "Les compétences requises sont obligatoires.")
        @Size(max = 5000, message = "Les compétences requises ne doivent pas dépasser 5 000 caractères.")
        String competencesRequises,

        @NotBlank(message = "Un e-mail ou un lien de candidature est obligatoire.")
        @Size(max = 255, message = "Le contact de candidature ne doit pas dépasser 255 caractères.")
        String contactCandidature,

        @Future(message = "La date limite doit être dans le futur.")
        LocalDateTime dateLimite,

        @NotEmpty(message = "Au moins une formation ciblée est obligatoire.")
        Set<@NotNull @Positive Long> formationsIds) {
}
