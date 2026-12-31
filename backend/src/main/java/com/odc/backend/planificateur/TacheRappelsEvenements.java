package com.odc.backend.planificateur;

import java.time.Clock;
import java.time.LocalDateTime;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.odc.backend.service.ServiceNotificationsCommunaute;

/**
 * Toutes les 15 minutes : rappel RAPPEL_EVENEMENT aux inscrits d'un événement
 * qui commence dans moins de 24 h (un seul rappel par inscription). Active par
 * défaut ; les tests la désactivent avec app.evenements.rappels-planifies=false
 * et appellent l'envoi eux-mêmes.
 */
@Component
@ConditionalOnProperty(name = "app.evenements.rappels-planifies", havingValue = "true", matchIfMissing = true)
public class TacheRappelsEvenements {

    private final ServiceNotificationsCommunaute notifications;
    private final Clock horloge;

    public TacheRappelsEvenements(ServiceNotificationsCommunaute notifications, Clock horloge) {
        this.notifications = notifications;
        this.horloge = horloge;
    }

    @Scheduled(cron = "0 */15 * * * *")
    public void rappels() {
        notifications.envoyerRappelsEvenements(LocalDateTime.now(horloge));
    }
}
