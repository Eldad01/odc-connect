package com.odc.backend.dto;

import com.odc.backend.entite.CategorieSignalement;

/**
 * Corps de POST /signalements : exactement une cible (messageId ou membreId),
 * un motif choisi dans la liste (categorie) et un texte facultatif (details,
 * 500 caractères au plus ; obligatoire pour AUTRE). Ancienne forme acceptée :
 * seulement « motif » (texte libre), enregistré comme AUTRE avec ce texte.
 */
public record SignalementRequete(Long messageId, Long membreId, CategorieSignalement categorie, String details,
        String motif) {

    /** Ancienne forme : un motif libre. */
    public SignalementRequete(Long messageId, Long membreId, String motif) {
        this(messageId, membreId, null, null, motif);
    }
}
