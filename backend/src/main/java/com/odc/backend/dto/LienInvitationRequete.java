package com.odc.backend.dto;

import com.odc.backend.entite.StatutParcours;
import com.odc.backend.entite.TypeLienInvitation;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Création d'un lien d'invitation (ADMIN). utilisationsMax vide : sans limite,
 * sauf pour un lien INDIVIDUEL (1 par défaut). emailInvite : lien réservé à cette adresse.
 */
public record LienInvitationRequete(

        @NotNull(message = "Le groupe est obligatoire.")
        Long groupeId,

        @NotNull(message = "Le statut de formation est obligatoire (EN_COURS, TERMINEE ou ABANDONNEE).")
        StatutParcours statutFormation,

        @NotNull(message = "Le type est obligatoire (INDIVIDUEL, CAMPAGNE ou RECRUTEMENT).")
        TypeLienInvitation type,

        @NotNull(message = "La durée de validité est obligatoire.")
        @Min(value = 1, message = "La durée de validité est de 1 à 30 jours.")
        @Max(value = 30, message = "La durée de validité est de 1 à 30 jours.")
        Integer dureeJours,

        @Min(value = 1, message = "Le nombre d'utilisations doit être d'au moins 1 (vide : sans limite).")
        Integer utilisationsMax,

        @Email(message = "L'adresse e-mail est invalide.")
        @Size(max = 255, message = "L'adresse e-mail ne doit pas dépasser 255 caractères.")
        String emailInvite) {
}
