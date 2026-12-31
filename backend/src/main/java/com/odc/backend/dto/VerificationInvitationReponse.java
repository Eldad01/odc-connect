package com.odc.backend.dto;

import java.time.LocalDateTime;

import com.odc.backend.entite.StatutParcours;

/**
 * Ce que montre la page d'inscription avant le formulaire : le groupe, la
 * formation, le statut de formation, l'adresse imposée (ou null) et le temps restant.
 */
public record VerificationInvitationReponse(GroupeCourtReponse groupe, FormationReponse formation,
        StatutParcours statutFormation, String emailImpose, LocalDateTime expireLe, long secondesRestantes) {
}
