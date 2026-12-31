package com.odc.backend.dto;

import java.util.List;

/**
 * GET /accueil/checklist : les 4 étapes dans l'ordre, le nombre terminé et la
 * prochaine étape (la première non terminée ; null quand tout est fait).
 */
public record ChecklistReponse(List<EtapeAccueilReponse> etapes, int nombreTerminees, int total,
        EtapeAccueilReponse prochaineEtape) {
}
