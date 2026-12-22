package com.odc.backend.dto;

import java.time.LocalDateTime;
import java.util.Set;

import com.odc.backend.entite.StatutOffre;
import com.odc.backend.entite.TypeOffre;

/** Offre renvoyée par l'API. */
public record OffreReponse(
        Long id,
        String titre,
        String organisation,
        TypeOffre typeContrat,
        String description,
        String competencesRequises,
        String contactCandidature,
        LocalDateTime datePublication,
        LocalDateTime dateLimite,
        StatutOffre statut,
        Set<Long> formationsIds) {
}
