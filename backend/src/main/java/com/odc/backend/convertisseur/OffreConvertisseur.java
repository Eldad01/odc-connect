package com.odc.backend.convertisseur;

import java.util.stream.Collectors;

import com.odc.backend.dto.OffreReponse;
import com.odc.backend.entite.Offre;

/** Passe de l'entité Offre au DTO renvoyé par l'API. */
public final class OffreConvertisseur {

    private OffreConvertisseur() {
    }

    public static OffreReponse versReponse(Offre offre) {
        return new OffreReponse(
                offre.getId(),
                offre.getTitre(),
                offre.getOrganisation(),
                offre.getTypeContrat(),
                offre.getDescription(),
                offre.getCompetencesRequises(),
                offre.getContactCandidature(),
                offre.getDatePublication(),
                offre.getDateLimite(),
                offre.getStatut(),
                offre.getFormations().stream()
                        .map(formation -> formation.getId())
                        .collect(Collectors.toUnmodifiableSet()));
    }
}
