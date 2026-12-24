package com.odc.backend.dto;

import java.time.LocalDateTime;
import java.util.List;

import com.odc.backend.entite.Role;

/** Un membre de l'annuaire (GET /membres), sans adresse e-mail. */
public record MembreReponse(Long id, String nom, String prenom, Role role,
        List<FormationReponse> formationsValidees, boolean enLigne, LocalDateTime derniereActivite) {
}
