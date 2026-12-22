package com.odc.backend.dto;

import java.time.LocalDateTime;

import com.odc.backend.entite.StatutOffre;

/**
 * Une offre de « Mes favoris » (US 08). Le statut affiché est EXPIREE dès que
 * la date limite
 * est passée, même avant le passage de la tâche d'expiration (RG 06).
 */
public record FavoriReponse(Long offreId, String titre, String organisation, LocalDateTime dateLimite,
        StatutOffre statut, LocalDateTime dateAjout) {
}