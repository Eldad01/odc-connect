package com.odc.backend.planificateur;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.odc.backend.service.ServiceJournalAdmin;

/** Chaque nuit à 3 h 30 : efface les traces du journal des administrateurs de plus de 12 mois. */
@Component
@ConditionalOnProperty(name = "app.journal.effacement-planifie", havingValue = "true", matchIfMissing = true)
public class TacheEffacementJournal {

    private static final Logger journal = LoggerFactory.getLogger(TacheEffacementJournal.class);

    private final ServiceJournalAdmin serviceJournal;

    public TacheEffacementJournal(ServiceJournalAdmin serviceJournal) {
        this.serviceJournal = serviceJournal;
    }

    @Scheduled(cron = "0 30 3 * * *")
    public void effacer() {
        int effacees = serviceJournal.effacerAnciennes();
        if (effacees > 0) {
            journal.info("Journal des administrateurs : {} traces de plus de 12 mois effacées", effacees);
        }
    }
}
