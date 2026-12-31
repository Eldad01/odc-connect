package com.odc.backend.dto;

import com.odc.backend.entite.RoleGroupe;

/**
 * Un groupe dont nous sommes tous les deux membres, avec le rôle de l'autre
 * personne et (lot 14) le nombre de membres actifs du groupe.
 */
public record GroupeCommunReponse(Long id, String intitule, RoleGroupe role, long nombreMembres) {
}
