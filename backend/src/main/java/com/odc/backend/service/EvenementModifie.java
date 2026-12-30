package com.odc.backend.service;

/**
 * Publié après la modification d'un événement (dates, lieu, lien Visio…), pour
 * prévenir plus tard les inscrits. Aucun écouteur pour l'instant.
 */
public record EvenementModifie(Long evenementId) {
}
