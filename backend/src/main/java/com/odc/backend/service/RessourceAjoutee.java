package com.odc.backend.service;

/** Publié après l'ajout d'une ressource Classroom, pour le futur lot des notifications. Aucun écouteur pour l'instant. */
public record RessourceAjoutee(Long ressourceId, Long groupeId, Long auteurId) {
}
