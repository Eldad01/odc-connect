package com.odc.backend.convertisseur;

import java.time.LocalDateTime;

import com.odc.backend.entite.Offre;
import com.odc.backend.entite.StatutOffre;

/**
 * Statut d'une offre tel qu'on l'affiche : EXPIREE dès que la date limite est
 * passée (RG 06).
 */
public final class StatutAffiche {

    private StatutAffiche() {
    }

    public static StatutOffre de(Offre offre) {
        if (offre.getStatut() == StatutOffre.ACTIVE && offre.getDateLimite() != null
                && offre.getDateLimite().isBefore(LocalDateTime.now())) {
            return StatutOffre.EXPIREE;
        }
        return offre.getStatut();
    }
}