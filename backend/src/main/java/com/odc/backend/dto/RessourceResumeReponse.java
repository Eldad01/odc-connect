package com.odc.backend.dto;

import java.time.LocalDateTime;

import com.odc.backend.entite.TypeRessource;

/** Une ressource dans une liste ; etat : TERMINE ou A_VOIR (pour moi). */
public record RessourceResumeReponse(Long id, Long moduleId, TypeRessource type, String titre, Integer dureeMinutes,
        Integer pages, String etat, LocalDateTime dateAjout) {
}
