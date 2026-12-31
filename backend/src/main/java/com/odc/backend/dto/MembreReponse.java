package com.odc.backend.dto;

import java.util.List;

import com.odc.backend.entite.Role;
import com.odc.backend.entite.RoleAffiche;

/**
 * Un membre de l'annuaire (GET /membres), sans adresse e-mail ni date exacte de
 * dernière activité : inactifDepuis est null s'il est en ligne ou n'a jamais été actif.
 * Lot 11 : roleAffiche (et son libellé) et promotions (intitulés de ses groupes).
 */
public record MembreReponse(Long id, String nom, String prenom, Role role,
        List<FormationReponse> formationsValidees, boolean enLigne, DureeInactivite inactifDepuis,
        RoleAffiche roleAffiche, String libelleRole, List<String> promotions) {

    /** Forme d'avant le lot 11. */
    public MembreReponse(Long id, String nom, String prenom, Role role, List<FormationReponse> formationsValidees,
            boolean enLigne, DureeInactivite inactifDepuis) {
        this(id, nom, prenom, role, formationsValidees, enLigne, inactifDepuis,
                role == Role.ADMIN ? RoleAffiche.ADMINISTRATEUR : RoleAffiche.PARTICIPANT,
                (role == Role.ADMIN ? RoleAffiche.ADMINISTRATEUR : RoleAffiche.PARTICIPANT).getLibelle(), List.of());
    }
}
