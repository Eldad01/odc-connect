package com.odc.backend.dto;

import java.util.List;

/**
 * GET /admin/tableau-de-bord, en une réponse : compteurs, les 4 plus
 * anciennes demandes d'adhésion en attente et les 2 signalements ouverts les
 * plus récents.
 */
public record TableauDeBordReponse(long demandesAdhesionEnAttente, long signalementsATraiter,
        long signalementsPrioritaires, long membresActifs, long membresEnLigne, long membresInactifsSixMois,
        long evenementsAVenirCeMois, List<DemandeAdhesionReponse> demandesEnAttente,
        List<SignalementReponse> derniersSignalements) {
}
