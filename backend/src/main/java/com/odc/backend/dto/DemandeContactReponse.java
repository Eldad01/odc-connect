package com.odc.backend.dto;

import java.time.LocalDateTime;

import com.odc.backend.entite.StatutDemande;

/** Une demande de contact, sans adresse e-mail. */
public record DemandeContactReponse(Long id, PersonneReponse demandeur, PersonneReponse destinataire,
        StatutDemande statut, LocalDateTime dateDemande, LocalDateTime dateReponse) {
}
