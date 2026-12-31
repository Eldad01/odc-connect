package com.odc.backend.service;

import java.util.List;

/**
 * Publié après la suppression d'un événement, avec les inscrits à prévenir de
 * l'annulation (EVENEMENT_ANNULE), le titre et le groupe (l'événement n'existe
 * plus quand la notification est créée).
 */
public record EvenementSupprime(Long evenementId, String titre, List<Long> inscritsIds, Long groupeId,
        Long auteurId) {
}
