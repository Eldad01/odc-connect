package com.odc.backend.dto;

import java.util.List;

/**
 * Résultat de la lecture d'un fichier d'importation de participants (US 01) :
 * les lignes valides à enregistrer et le rapport des lignes refusées.
 */
public record ResultatLectureParticipants(
        List<LigneParticipantValide> lignesValides,
        List<LigneParticipantRefusee> lignesRefusees) {

    public ResultatLectureParticipants {
        lignesValides = List.copyOf(lignesValides);
        lignesRefusees = List.copyOf(lignesRefusees);
    }
}
