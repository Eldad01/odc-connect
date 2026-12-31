package com.odc.backend.service;

/** Publié après le traitement d'un signalement : SIGNALEMENT_TRAITE pour son auteur. */
public record SignalementTraite(Long signalementId, Long auteurId, Long adminId) {
}
