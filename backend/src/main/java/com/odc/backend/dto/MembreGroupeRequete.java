package com.odc.backend.dto;

import com.odc.backend.entite.RoleGroupe;

import jakarta.validation.constraints.NotNull;

/** Ajout d'une personne à un groupe (POST /groupes/{id}/membres). */
public record MembreGroupeRequete(

        @NotNull(message = "L'utilisateur est obligatoire.")
        Long utilisateurId,

        @NotNull(message = "Le rôle est obligatoire.")
        RoleGroupe role) {
}
