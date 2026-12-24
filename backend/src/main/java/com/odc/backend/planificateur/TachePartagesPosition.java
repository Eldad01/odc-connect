package com.odc.backend.planificateur;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.odc.backend.service.ServicePositions;

/** Toutes les 5 minutes : supprime les partages de position expirés (aucune position gardée). */
@Component
public class TachePartagesPosition {

    private static final Logger journal = LoggerFactory.getLogger(TachePartagesPosition.class);

    private final ServicePositions servicePositions;

    public TachePartagesPosition(ServicePositions servicePositions) {
        this.servicePositions = servicePositions;
    }

    @Scheduled(cron = "0 */5 * * * *")
    public void supprimerPartagesExpires() {
        int nombre = servicePositions.supprimerPartagesExpires();
        if (nombre > 0) {
            // Seulement un nombre : ni qui, ni où.
            journal.info("{} partage(s) de position expire(s) supprime(s)", nombre);
        }
    }
}
