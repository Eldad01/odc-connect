package com.odc.backend.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Inscription publique par lien d'invitation : téléphone et acceptation de la charte obligatoires. */
public record InscriptionInvitationRequete(

        @NotBlank(message = "Le jeton est obligatoire.")
        @Size(max = 200, message = "Jeton invalide.")
        String jeton,

        @NotBlank(message = "Le prénom est obligatoire.")
        @Size(max = 100, message = "Le prénom ne doit pas dépasser 100 caractères.")
        String prenom,

        @NotBlank(message = "Le nom est obligatoire.")
        @Size(max = 100, message = "Le nom ne doit pas dépasser 100 caractères.")
        String nom,

        @NotBlank(message = "L'adresse e-mail est obligatoire.")
        @Email(message = "L'adresse e-mail est invalide.")
        @Size(max = 255, message = "L'adresse e-mail ne doit pas dépasser 255 caractères.")
        String email,

        @NotBlank(message = "Le téléphone est obligatoire.")
        @Size(max = 30, message = "Le téléphone est invalide.")
        String telephone,

        @NotNull(message = "Le mot de passe est obligatoire.")
        @Size(min = 8, max = 72, message = "Le mot de passe doit contenir entre 8 et 72 caractères.")
        String motDePasse,

        Boolean charteAcceptee) {
}
