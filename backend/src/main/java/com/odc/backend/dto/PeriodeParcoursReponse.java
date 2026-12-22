package com.odc.backend.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

import com.odc.backend.entite.StatutParcours;
import com.odc.backend.entite.StatutVerification;

/**
 * Periode (session) d'une formation suivie par un participant (US 10), avec
 * son etat de verification.
 */
public record PeriodeParcoursReponse(
        Long id,
        LocalDate dateDebut,
        LocalDate dateFin,
        StatutParcours statut,
        boolean certificatObtenu,
        StatutVerification verification,
        String motifRefus,
        LocalDateTime dateDeclaration) {
}
