package com.odc.backend.dto;

import com.odc.backend.entite.StatutParcours;

/** Ligne valide lue dans un fichier d'importation de participants (US 01). */
public record LigneParticipantValide(
        String nom,
        String prenom,
        String email,
        String formation,
        StatutParcours statut) {
}
