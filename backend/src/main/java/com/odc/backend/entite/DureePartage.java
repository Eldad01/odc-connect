package com.odc.backend.entite;

import java.time.Duration;

/** Durée d'un partage de position ; ILLIMITEE : jusqu'à ce que l'utilisateur l'arrête. */
public enum DureePartage {
    UNE_HEURE(Duration.ofHours(1)),
    HUIT_HEURES(Duration.ofHours(8)),
    ILLIMITEE(null);

    private final Duration duree;

    DureePartage(Duration duree) {
        this.duree = duree;
    }

    /** Durée du partage, ou null s'il est illimité. */
    public Duration getDuree() {
        return duree;
    }
}
