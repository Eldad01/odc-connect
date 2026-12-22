package com.odc.backend.dto;

import java.util.List;

/** Formation suivie par un participant avec toutes ses periodes (US 10). */
public record ParcoursReponse(Long id, FormationReponse formation, List<PeriodeParcoursReponse> periodes) {

    public ParcoursReponse {
        periodes = List.copyOf(periodes);
    }
}
