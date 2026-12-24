package com.odc.backend.dto;

import java.time.LocalDateTime;
import java.util.List;

import com.odc.backend.entite.VisibilitePosition;

/**
 * Mon partage de position. actif = false : mode fantôme (aucun partage), tous
 * les autres champs valent null ou sont vides.
 */
public record PartagePositionReponse(boolean actif, VisibilitePosition visibilite,
        List<PersonneReponse> destinataires, LocalDateTime dateDebut, LocalDateTime dateFin, Double latitude,
        Double longitude, Integer precisionMetres, LocalDateTime datePosition) {

    /** Mode fantôme : personne ne voit la position. */
    public static PartagePositionReponse modeFantome() {
        return new PartagePositionReponse(false, null, List.of(), null, null, null, null, null, null);
    }
}
