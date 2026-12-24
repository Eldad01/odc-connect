package com.odc.backend.dto;

import java.util.List;

import com.odc.backend.entite.DureePartage;
import com.odc.backend.entite.VisibilitePosition;

import jakarta.validation.constraints.NotNull;

/**
 * Corps de PUT /positions/moi. destinataires : obligatoire et seulement pour
 * CHOISIS. TOUS exige confirmeTous=true (absent = false).
 */
public record PartagePositionRequete(
        @NotNull(message = "La visibilité est obligatoire (CONTACTS, CHOISIS ou TOUS).") VisibilitePosition visibilite,
        List<Long> destinataires,
        @NotNull(message = "La durée est obligatoire (UNE_HEURE, HUIT_HEURES ou ILLIMITEE).") DureePartage duree,
        Boolean confirmeTous) {
}
