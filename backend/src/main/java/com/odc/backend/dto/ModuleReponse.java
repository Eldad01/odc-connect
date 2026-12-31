package com.odc.backend.dto;

import java.util.List;

/** Un module du parcours ; etat : TERMINE, EN_COURS ou A_VENIR (pour moi). */
public record ModuleReponse(Long id, int ordre, String titre, String etat, long terminees, long total,
        List<RessourceResumeReponse> ressources) {
}
