package com.odc.backend.dto;

import java.util.List;

/**
 * Résultat d'une importation de participants (US 01) : comptes créés, parcours
 * ajoutés à des comptes existants et rapport des lignes refusées (lecture ou
 * conflit en base).
 */
public record ResultatImportationParticipants(
        int comptesCrees,
        int parcoursAjoutes,
        List<LigneParticipantRefusee> lignesRefusees) {

    public ResultatImportationParticipants {
        lignesRefusees = List.copyOf(lignesRefusees);
    }
}
