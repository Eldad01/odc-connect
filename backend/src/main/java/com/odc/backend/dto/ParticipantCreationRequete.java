package com.odc.backend.dto;

import com.odc.backend.entite.StatutParcours;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Données reçues pour inscrire un participant (US 01 : cinq champs obligatoires). */
public record ParticipantCreationRequete(

        @NotBlank(message = "Le nom est obligatoire.")
        @Size(max = 100, message = "Le nom ne doit pas dépasser 100 caractères.")
        String nom,

        @NotBlank(message = "Le prénom est obligatoire.")
        @Size(max = 100, message = "Le prénom ne doit pas dépasser 100 caractères.")
        String prenom,

        @NotBlank(message = "L'adresse e-mail est obligatoire.")
        @Email(message = "L'adresse e-mail est invalide.")
        @Size(max = 255, message = "L'adresse e-mail ne doit pas dépasser 255 caractères.")
        String email,

        @NotNull(message = "La formation est obligatoire.")
        Long formationId,

        @NotNull(message = "Le statut de la formation est obligatoire.")
        StatutParcours statut) {
}
