package com.odc.backend.dto;

import java.time.LocalDateTime;
import java.util.List;

import com.odc.backend.entite.NiveauPosition;

import com.odc.backend.entite.VisibilitePosition;

/**
 * Mon partage de position. actif = false : mode fantôme (aucun partage), tous
 * les autres champs valent null ou sont vides. Lot 12 : latitude et longitude sont
 * arrondies au niveau ; precisionMetres et dateFin valent toujours null ; zone
 * est ce que voient les autres.
 */
public record PartagePositionReponse(boolean actif, VisibilitePosition visibilite,
        List<PersonneReponse> destinataires, LocalDateTime dateDebut, LocalDateTime dateFin, Double latitude,
        Double longitude, Integer precisionMetres, LocalDateTime datePosition, NiveauPosition niveau,
        String zone) {

    /** Mode fantôme : personne ne voit la position. */
    public static PartagePositionReponse modeFantome() {
        return modeFantome(null, null);
    }

    /** Mode fantôme, avec mon niveau de précision (gardé même partage désactivé). */
    public static PartagePositionReponse modeFantome(NiveauPosition niveau, String zone) {
        return new PartagePositionReponse(false, null, List.of(), null, null, null, null, null, null, niveau, zone);
    }
}
