package com.odc.backend.service;

/**
 * Publié pour chaque personne nouvellement mentionnée dans une publication ou un
 * commentaire (commentaireId vide pour une publication). Aucun écouteur pour l'instant.
 */
public record MentionAjoutee(Long utilisateurId, Long auteurId, Long publicationId, Long commentaireId) {
}
