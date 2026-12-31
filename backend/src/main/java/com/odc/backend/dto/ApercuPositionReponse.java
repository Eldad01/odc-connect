package com.odc.backend.dto;

import com.odc.backend.entite.NiveauPosition;

/** Ce que voient les autres membres de ma position : le niveau et la zone affichée (ou null). */
public record ApercuPositionReponse(NiveauPosition niveau, String zone) {
}
