package com.odc.backend.dto;

import java.time.LocalDateTime;
import java.util.List;

import com.odc.backend.entite.Role;
import com.odc.backend.entite.RoleAffiche;

/**
 * Profil public d'un membre (GET /membres/{id}), sans adresse e-mail ni date
 * exacte de dernière activité (inactifDepuis) : la date de création du compte et
 * sa relation avec l'utilisateur connecté en plus, bio, ville, pays et les
 * groupes communs (jamais le téléphone).
 * Lot 14 : rôle affiché (et son libellé), nombre de contributions visibles par
 * l'utilisateur connecté et nombre de groupes du membre.
 */
public record MembreDetailReponse(Long id, String nom, String prenom, Role role,
        List<FormationReponse> formationsValidees, boolean enLigne, DureeInactivite inactifDepuis,
        LocalDateTime membreDepuis, RelationMembre relation, String bio, String ville, String pays,
        List<GroupeCommunReponse> groupesCommuns, RoleAffiche roleAffiche, String libelleRole,
        long nombreContributions, long nombreGroupes) {
}
