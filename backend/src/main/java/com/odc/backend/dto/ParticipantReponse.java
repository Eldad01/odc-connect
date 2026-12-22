package com.odc.backend.dto;

import com.odc.backend.entite.StatutCompte;

/** Participant renvoyé par l'API. */
public record ParticipantReponse(Long id, String nom, String prenom, String email, StatutCompte statut) {
}
