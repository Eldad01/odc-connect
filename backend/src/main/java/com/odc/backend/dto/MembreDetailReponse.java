package com.odc.backend.dto;

import java.time.LocalDateTime;
import java.util.List;

import com.odc.backend.entite.Role;

/**
 * Profil public d'un membre (GET /membres/{id}), sans adresse e-mail : la date
 * de création du compte et sa relation avec l'utilisateur connecté en plus.
 */
public record MembreDetailReponse(Long id, String nom, String prenom, Role role,
        List<FormationReponse> formationsValidees, boolean enLigne, LocalDateTime derniereActivite,
        LocalDateTime membreDepuis, RelationMembre relation) {
}
