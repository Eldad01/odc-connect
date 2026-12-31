package com.odc.backend.service;

/**
 * Publié après l'inscription d'une personne à un événement. Point d'entrée du
 * futur lot des notifications : c'est ici qu'on enverra le lien Visio à
 * l'inscrit (écouteur @TransactionalEventListener, après la validation en base).
 * Aucun écouteur pour l'instant.
 */
public record InscriptionEvenementConfirmee(Long evenementId, Long utilisateurId) {
}
