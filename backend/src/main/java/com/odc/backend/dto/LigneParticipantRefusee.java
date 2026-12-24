package com.odc.backend.dto;

/** Ligne refusée lors de la lecture d'un fichier d'importation de participants (US 01). */
public record LigneParticipantRefusee(int ligne, String motif) {
}
