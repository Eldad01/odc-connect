package com.odc.backend.dto;

import com.odc.backend.entite.NiveauPosition;

/**
 * Un membre de « Près de vous » (D05) : sa catégorie de proximité, jamais la
 * distance ni l'e-mail ; zone selon son niveau (comme sur la carte).
 */
public record PresDeMoiReponse(Long id, String nom, String prenom, NiveauPosition niveau, String zone,
        Proximite proximite, boolean enLigne) {
}
