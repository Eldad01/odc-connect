package com.odc.backend.service;

/**
 * Publié après la création d'un événement : NOUVEL_EVENEMENT pour ceux qui le
 * voient (« L'atelier … est ouvert aux inscriptions »).
 */
public record EvenementCree(Long evenementId, Long auteurId) {
}
