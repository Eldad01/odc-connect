package com.odc.backend.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * Horloge des tests : elle reste à l'heure donnée et on l'avance à la main
 * (par exemple de 16 minutes) pour simuler le temps sans attendre.
 */
class HorlogeReglable extends Clock {

    private Instant maintenant;

    HorlogeReglable(Instant depart) {
        this.maintenant = depart;
    }

    void avancer(Duration duree) {
        maintenant = maintenant.plus(duree);
    }

    @Override
    public Instant instant() {
        return maintenant;
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }
}
