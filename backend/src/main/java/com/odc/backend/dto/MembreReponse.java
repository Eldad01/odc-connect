package com.odc.backend.dto;

import java.util.List;

import com.odc.backend.entite.Role;

/**
 * Un membre de l'annuaire (GET /membres), sans adresse e-mail ni date exacte de
 * dernière activité : inactifDepuis est null s'il est en ligne ou n'a jamais été actif.
 */
public record MembreReponse(Long id, String nom, String prenom, Role role,
        List<FormationReponse> formationsValidees, boolean enLigne, DureeInactivite inactifDepuis) {
}
