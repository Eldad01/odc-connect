package com.odc.backend.dto;

import java.time.LocalDateTime;
import java.util.Set;

import com.odc.backend.entite.TypeOffre;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** Données facultatives reçues pour modifier seulement les champs envoyés. */
public record OffreModificationPartielleRequete(

        @Size(max = 200, message = "Le titre ne doit pas dépasser 200 caractères.")
        String titre,

        @Size(max = 200, message = "L'organisation ne doit pas dépasser 200 caractères.")
        String organisation,

        TypeOffre typeContrat,

        @Size(max = 10000, message = "La description ne doit pas dépasser 10 000 caractères.")
        String description,

        @Size(max = 5000, message = "Les compétences requises ne doivent pas dépasser 5 000 caractères.")
        String competencesRequises,

        @Size(max = 255, message = "Le contact de candidature ne doit pas dépasser 255 caractères.")
        String contactCandidature,

        @Future(message = "La date limite doit être dans le futur.")
        LocalDateTime dateLimite,

        @Size(min = 1, message = "Au moins une formation ciblée est obligatoire.")
        Set<@NotNull @Positive Long> formationsIds) {
}
