package com.odc.backend.dto;

import com.odc.backend.entite.RoleGroupe;

import jakarta.validation.constraints.NotNull;

/** Nouveau rôle d'un membre (PATCH /groupes/{id}/membres/{utilisateurId}). */
public record RoleGroupeRequete(

        @NotNull(message = "Le rôle est obligatoire.")
        RoleGroupe role) {
}
