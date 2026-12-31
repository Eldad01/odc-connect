package com.odc.backend.service;

/** Publié après le traitement d'une demande d'adhésion : ADHESION_ACCEPTEE ou ADHESION_REFUSEE pour le demandeur. */
public record DemandeAdhesionTraitee(Long demandeId, Long demandeurId, Long adminId, boolean acceptee) {
}
