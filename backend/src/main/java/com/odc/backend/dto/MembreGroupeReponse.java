package com.odc.backend.dto;

import java.time.LocalDateTime;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.odc.backend.entite.RoleGroupe;
import com.odc.backend.entite.StatutCompte;

/**
 * Un membre d'un groupe, sans adresse e-mail ni date de dernière activité :
 * seulement « en ligne » ou non. statutCompte n'est renvoyé qu'à l'administrateur
 * (absent du JSON pour un participant).
 */
public record MembreGroupeReponse(Long utilisateurId, String nom, String prenom, RoleGroupe role,
        boolean enLigne, LocalDateTime dateAdhesion,
        @JsonInclude(JsonInclude.Include.NON_NULL) StatutCompte statutCompte) {
}
