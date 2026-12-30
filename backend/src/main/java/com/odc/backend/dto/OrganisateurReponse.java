package com.odc.backend.dto;

import com.odc.backend.entite.Role;
import com.odc.backend.entite.RoleGroupe;

/**
 * Organisateur d'un événement, sans e-mail. roleGroupe : son rôle dans le groupe
 * de l'événement s'il en est membre, sinon null.
 */
public record OrganisateurReponse(Long id, String nom, String prenom, Role role, RoleGroupe roleGroupe) {
}
