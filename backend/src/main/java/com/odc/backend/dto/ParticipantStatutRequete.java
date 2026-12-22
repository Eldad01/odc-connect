package com.odc.backend.dto;

import com.odc.backend.entite.StatutCompte;

import jakarta.validation.constraints.NotNull;

/** Données reçues pour changer le statut d'un compte participant (US 01). */
public record ParticipantStatutRequete(

        @NotNull(message = "Le statut est obligatoire.")
        StatutCompte statut) {
}
