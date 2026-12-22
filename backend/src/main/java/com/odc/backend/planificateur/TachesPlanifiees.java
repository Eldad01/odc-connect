package com.odc.backend.planificateur;

import java.time.LocalDateTime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.odc.backend.service.ServiceMaintenance;
import com.odc.backend.service.ServiceNotification;

/** Tâches lancées automatiquement à heure fixe (section 3.6). */
@Component
public class TachesPlanifiees {

    private static final Logger journal = LoggerFactory.getLogger(TachesPlanifiees.class);

    private final ServiceNotification serviceNotification;
    private final ServiceMaintenance serviceMaintenance;

    public TachesPlanifiees(ServiceNotification serviceNotification, ServiceMaintenance serviceMaintenance) {
        this.serviceNotification = serviceNotification;
        this.serviceMaintenance = serviceMaintenance;
    }

    /**
     * Toutes les 15 minutes : rappels des offres qui se terminent dans les 24
     * heures.
     */
    @Scheduled(cron = "0 */15 * * * *")
    public void rappels() {
        serviceNotification.envoyerRappels(LocalDateTime.now());
    }

    /**
     * Toutes les 15 minutes : expiration des offres dont la date limite est
     * dépassée.
     */
    @Scheduled(cron = "0 */15 * * * *")
    public void expiration() {
        int nombre = serviceMaintenance.expirerOffres(LocalDateTime.now());
        if (nombre > 0) {
            journal.info("{} offre(s) expiree(s)", nombre);
        }
    }

    /** Chaque nuit à 3 h : suppression des jetons utilisés ou expirés. */
    @Scheduled(cron = "0 0 3 * * *")
    public void nettoyage() {
        int nombre = serviceMaintenance.nettoyerJetons(LocalDateTime.now());
        journal.info("{} jeton(s) supprime(s)", nombre);
    }
}