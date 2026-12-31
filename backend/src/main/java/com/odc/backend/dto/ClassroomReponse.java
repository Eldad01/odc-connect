package com.odc.backend.dto;

import java.util.List;

/**
 * Le Classroom d'un groupe : le parcours (null s'il n'est pas encore créé), ma
 * progression, la prochaine ressource à voir (« Continuer », null si tout est fini)
 * et les modules.
 */
public record ClassroomReponse(Long groupeId, Parcours parcours, ProgressionReponse progression,
        RessourceResumeReponse prochaineRessource, List<ModuleReponse> modules) {

    public record Parcours(String titre, String description) {
    }
}
