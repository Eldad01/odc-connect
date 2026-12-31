package com.odc.backend.service;

/**
 * Publié après la création d'une publication, pour le futur lot des
 * notifications. Aucun écouteur pour l'instant.
 */
public record PublicationCreee(Long publicationId, Long auteurId, Long groupeId) {
}
