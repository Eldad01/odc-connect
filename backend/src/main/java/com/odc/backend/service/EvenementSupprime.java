package com.odc.backend.service;

import java.util.List;

/**
 * Publié après la suppression d'un événement, avec les inscrits à prévenir de
 * l'annulation. Aucun écouteur pour l'instant.
 */
public record EvenementSupprime(Long evenementId, String titre, List<Long> inscritsIds) {
}
