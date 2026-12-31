package com.odc.backend.dto;

import java.time.LocalDateTime;
import java.util.List;

import com.odc.backend.entite.FormatEvenement;
import com.odc.backend.entite.TypeEvenement;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Création ou remplacement d'un événement (ADMIN). Contrôles du service : fin
 * après début, lieu obligatoire en présentiel, lien Visio (https) obligatoire en
 * ligne, groupe existant.
 */
public record EvenementRequete(

        @NotBlank(message = "Le titre est obligatoire.")
        @Size(max = 150, message = "Le titre ne doit pas dépasser 150 caractères.")
        String titre,

        @Size(max = 5000, message = "La description ne doit pas dépasser 5 000 caractères.")
        String description,

        @NotNull(message = "Le type est obligatoire.")
        TypeEvenement type,

        @NotNull(message = "La date de début est obligatoire.")
        LocalDateTime debut,

        @NotNull(message = "La date de fin est obligatoire.")
        LocalDateTime fin,

        @NotNull(message = "Le format est obligatoire.")
        FormatEvenement format,

        @Size(max = 150, message = "Le lieu ne doit pas dépasser 150 caractères.")
        String lieu,

        @Size(max = 500, message = "Le lien Visio ne doit pas dépasser 500 caractères.")
        String lienVisio,

        @Min(value = 1, message = "Le nombre de places doit être au moins 1 (vide : illimité).")
        Integer places,

        Long groupeId,

        @Size(max = 30, message = "Le déroulé a 30 étapes au plus.")
        List<@Valid EtapeDerouleRequete> deroule) {
}
