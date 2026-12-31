package com.odc.backend.dto;

import jakarta.validation.constraints.Size;

/** Corps (facultatif) de POST /groupes/{id}/demandes : un message de 500 caractères au plus. */
public record DemandeAdhesionRequete(
        @Size(max = 500, message = "Le message ne doit pas dépasser 500 caractères.") String message) {
}
