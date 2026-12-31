package com.odc.backend.service;

/** Publié après l'ajout d'un commentaire, pour le futur lot des notifications. Aucun écouteur pour l'instant. */
public record CommentaireAjoute(Long commentaireId, Long publicationId, Long auteurId, Long parentId) {
}
