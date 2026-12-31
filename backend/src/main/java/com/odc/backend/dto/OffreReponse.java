package com.odc.backend.dto;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import com.odc.backend.entite.ContratOffre;
import com.odc.backend.entite.StatutOffre;
import com.odc.backend.entite.TypeOffre;

/**
 * Offre renvoyée par l'API. contactCandidature est calculé : emailContact s'il
 * existe, sinon lienSite (sinon l'ancienne valeur d'avant V9).
 */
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
        Set<Long> formationsIds,
        String lieu,
        String duree,
        ContratOffre contrat,
        List<String> missions,
        String lienSite,
        String emailContact,
        boolean pdfDisponible,
        LocalDateTime dateCloture) {
}
