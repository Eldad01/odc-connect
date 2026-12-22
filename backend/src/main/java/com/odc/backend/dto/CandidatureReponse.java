package com.odc.backend.dto;

import java.time.LocalDateTime;

import com.odc.backend.entite.StatutOffre;

/**
 * Une offre de « Mes candidatures » (US 11), avec le statut actuel de l'offre.
 */
public record CandidatureReponse(Long offreId, String titre, String organisation, StatutOffre statut,
        LocalDateTime dateCandidature) {
}