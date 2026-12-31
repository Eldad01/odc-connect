package com.odc.backend.dto;

import java.util.List;

import com.odc.backend.entite.DureePartage;
import com.odc.backend.entite.VisibilitePosition;

import jakarta.validation.constraints.NotNull;

/**
 * Corps de PUT /positions/moi. destinataires : obligatoire et seulement pour
 * CHOISIS. Lot 12 : duree et confirmeTous sont encore acceptés mais ignorés
 * (un partage reste actif jusqu'à ce qu'on le désactive ; la position est arrondie).
 */
public record PartagePositionRequete(
        @NotNull(message = "La visibilité est obligatoire (CONTACTS, CHOISIS ou TOUS).") VisibilitePosition visibilite,
        List<Long> destinataires,
        DureePartage duree,
        Boolean confirmeTous) {
}
