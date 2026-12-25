package com.odc.backend.planificateur;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.odc.backend.service.CompteurConsultations;

/**
 * Toutes les 30 secondes : écrit en base les consultations d'offres comptées en
 * mémoire. Active par défaut ; les tests la désactivent avec
 * app.consultations.ecriture-planifiee=false pour rester déterministes (ils
 * écrivent alors le lot eux-mêmes).
 */
@Component
@ConditionalOnProperty(name = "app.consultations.ecriture-planifiee", havingValue = "true", matchIfMissing = true)
public class TacheConsultations {

    private final CompteurConsultations compteurConsultations;

    public TacheConsultations(CompteurConsultations compteurConsultations) {
        this.compteurConsultations = compteurConsultations;
    }

    @Scheduled(fixedDelay = 30_000, initialDelay = 30_000)
    public void ecrireConsultations() {
        compteurConsultations.ecrire();
    }
}
