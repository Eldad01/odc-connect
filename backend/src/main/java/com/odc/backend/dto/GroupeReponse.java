package com.odc.backend.dto;

import com.odc.backend.entite.RoleGroupe;

/**
 * Un groupe dans une liste (GET /groupes). monRole est vide si l'utilisateur
 * connecté n'en est pas membre (administrateur).
 */
public record GroupeReponse(Long id, String intitule, FormationReponse formation,
        long nombreMembres, long nombreEnLigne, RoleGroupe monRole) {
}
