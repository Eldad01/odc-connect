package com.odc.backend.service;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Écoute les événements des autres parties et déclenche les notifications (US
 * 05).
 */
@Component
public class EcouteurNotifications {

    private final ServiceNotification serviceNotification;

    public EcouteurNotifications(ServiceNotification serviceNotification) {
        this.serviceNotification = serviceNotification;
    }

    /**
     * Une offre vient d'être publiée : on prévient les participants, en
     * arrière-plan.
     */
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void offrePubliee(OffrePublieeEvenement evenement) {
        serviceNotification.notifierNouvelleOffre(evenement.offreId());
    }
}