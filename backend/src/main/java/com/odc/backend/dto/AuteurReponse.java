package com.odc.backend.dto;

import com.odc.backend.entite.Role;
import com.odc.backend.entite.RoleGroupe;

/** Auteur d'une publication, sans e-mail ; roleGroupe : son rôle dans le groupe de la publication, ou null. */
public record AuteurReponse(Long id, String nom, String prenom, Role role, RoleGroupe roleGroupe) {
}
