package com.odc.backend.dto;

import java.time.LocalDateTime;
import java.util.List;

import com.odc.backend.entite.RoleGroupe;

/**
 * Détail d'un groupe (GET /groupes/{id}). encadrement : les membres dont le rôle
 * n'est pas MEMBRE (formateurs, intervenants, modérateurs).
 * Lot 14 : banniere et video (null s'il n'y en a pas), nombrePhotos de la galerie
 * et nombreRessources du Classroom.
 */
public record GroupeDetailReponse(Long id, String intitule, FormationReponse formation, String description,
        LocalDateTime dateCreation, long nombreMembres, long nombreEnLigne, RoleGroupe monRole,
        List<MembreGroupeReponse> encadrement, ImageGroupeReponse banniere, VideoGroupeReponse video,
        long nombrePhotos, long nombreRessources) {
}
