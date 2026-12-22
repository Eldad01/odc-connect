package com.odc.backend.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import com.odc.backend.entite.StatutParcours;
import com.odc.backend.entite.StatutVerification;

/**
 * Période présentée à l'administrateur pour vérification (US 10, RG 13, RG 14).
 * Indique s'il s'agit d'un nouveau parcours (aucune période déjà validée dans
 * cette formation) ou d'une nouvelle période d'une formation déjà validée, avec
 * l'historique des périodes validées de ce parcours.
 */
public record PeriodeVerificationReponse(
        Long id,
        Long parcoursId,
        FormationReponse formation,
        ParticipantReponse participant,
        LocalDate dateDebut,
        LocalDate dateFin,
        StatutParcours statut,
        boolean certificatObtenu,
        StatutVerification verification,
        String motifRefus,
        LocalDateTime dateDeclaration,
        boolean nouveauParcours,
        List<PeriodeParcoursReponse> periodesValidees) {

    public PeriodeVerificationReponse {
        periodesValidees = List.copyOf(periodesValidees);
    }
}
