package com.odc.backend.service;

import java.time.LocalDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.JetonDepot;
import com.odc.backend.depot.OffreDepot;

/** Travaux d'entretien lancés par les tâches planifiées (section 3.6). */
@Service
public class ServiceMaintenance {

    private final OffreDepot offreDepot;
    private final JetonDepot jetonDepot;

    public ServiceMaintenance(OffreDepot offreDepot, JetonDepot jetonDepot) {
        this.offreDepot = offreDepot;
        this.jetonDepot = jetonDepot;
    }

    /**
     * Expire les offres dont la date limite est dépassée (RG 06). Renvoie leur
     * nombre.
     */
    @Transactional
    public int expirerOffres(LocalDateTime maintenant) {
        return offreDepot.expirerOffresDepassees(maintenant);
    }

    /** Supprime les jetons utilisés ou expirés. Renvoie leur nombre. */
    @Transactional
    public int nettoyerJetons(LocalDateTime maintenant) {
        return jetonDepot.supprimerJetonsInutilisables(maintenant);
    }
}