package com.odc.backend.dto;

import java.time.LocalDateTime;

import com.odc.backend.entite.StatutDemande;

/**
 * Une demande d'adhésion, sans adresse e-mail. traitePar, dateTraitement et
 * motifRefus valent null tant qu'elle est en attente.
 */
public record DemandeAdhesionReponse(Long id, PersonneReponse demandeur, GroupeCourtReponse groupe,
        FormationReponse formation, String message, StatutDemande statut, LocalDateTime dateDemande,
        PersonneReponse traitePar, LocalDateTime dateTraitement, String motifRefus) {
}
