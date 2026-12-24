package com.odc.backend.dto;

import java.time.LocalDateTime;

/** Position d'un membre visible sur la carte (GET /positions), sans adresse e-mail. */
public record PositionMembreReponse(Long id, String nom, String prenom, Double latitude, Double longitude,
        Integer precisionMetres, LocalDateTime datePosition) {
}
