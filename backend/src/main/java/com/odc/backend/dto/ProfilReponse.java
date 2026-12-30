package com.odc.backend.dto;

import com.odc.backend.entite.Role;

/**
 * Mon profil (GET et PATCH /moi/profil). Le téléphone n'est jamais renvoyé en
 * clair : telephoneMasque montre ses 2 premiers et 2 derniers chiffres
 * (« 77 •• •• 67 »), ou vaut null s'il n'est pas renseigné.
 */
public record ProfilReponse(Long id, String nom, String prenom, String email, Role role,
        String bio, String ville, String pays, String telephoneMasque) {
}
