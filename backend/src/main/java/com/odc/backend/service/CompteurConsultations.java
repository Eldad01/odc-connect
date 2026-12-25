package com.odc.backend.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.odc.backend.depot.OffreDepot;

import jakarta.annotation.PreDestroy;

/**
 * Compteur de consultations des offres (US 02, US 09). Chaque consultation est
 * comptée en mémoire ; les totaux sont écrits en base par lot toutes les 30
 * secondes, à l'arrêt de l'application, et juste avant le calcul des
 * statistiques : plus aucune écriture (ni verrou de ligne) à chaque
 * GET /offres/{id}. Une requête UPDATE par offre consultée.
 */
@Component
public class CompteurConsultations {

    private static final Logger journal = LoggerFactory.getLogger(CompteurConsultations.class);

    /** Offre -> consultations pas encore écrites en base. */
    private final Map<Long, Long> enAttente = new ConcurrentHashMap<>();

    private final OffreDepot offreDepot;
    private final TransactionTemplate transaction;

    public CompteurConsultations(OffreDepot offreDepot, PlatformTransactionManager gestionnaireTransactions) {
        this.offreDepot = offreDepot;
        this.transaction = new TransactionTemplate(gestionnaireTransactions);
    }

    /** Compte une consultation de cette offre (en mémoire, sans requête). */
    public void ajouter(Long offreId) {
        enAttente.merge(offreId, 1L, Long::sum);
    }

    /** Consultations comptées en mémoire et pas encore écrites pour cette offre. */
    public long enAttente(Long offreId) {
        return enAttente.getOrDefault(offreId, 0L);
    }

    /**
     * Écrit en base les consultations accumulées, une requête par offre, dans une
     * transaction (ou celle en cours). En cas d'erreur, les nombres sont remis en
     * mémoire pour le lot suivant. Renvoie le nombre d'offres mises à jour.
     */
    @Scheduled(fixedDelay = 30_000, initialDelay = 30_000)
    public int ecrire() {
        if (enAttente.isEmpty()) {
            return 0;
        }
        Map<Long, Long> lot = new LinkedHashMap<>();
        for (Long offreId : new ArrayList<>(enAttente.keySet())) {
            // remove est atomique : une consultation comptée juste après part dans le lot suivant.
            Long nombre = enAttente.remove(offreId);
            if (nombre != null && nombre > 0) {
                lot.put(offreId, nombre);
            }
        }
        if (lot.isEmpty()) {
            return 0;
        }
        try {
            transaction.executeWithoutResult(statut -> lot.forEach(offreDepot::ajouterConsultations));
            return lot.size();
        } catch (RuntimeException erreur) {
            lot.forEach((offreId, nombre) -> enAttente.merge(offreId, nombre, Long::sum));
            journal.warn("Consultations non écrites, nouvel essai au prochain lot : {}",
                    erreur.getClass().getSimpleName());
            return 0;
        }
    }

    /** À l'arrêt de l'application : rien n'est perdu. */
    @PreDestroy
    public void ecrireAvantArret() {
        int nombre = ecrire();
        if (nombre > 0) {
            journal.info("Consultations de {} offre(s) écrites avant l'arrêt", nombre);
        }
    }
}
