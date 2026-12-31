package com.odc.backend.convertisseur;

import java.util.List;
import java.util.stream.Collectors;

import com.odc.backend.dto.OffreReponse;
import com.odc.backend.dto.OffreResumeReponse;
import com.odc.backend.entite.Offre;

/** Passe de l'entité Offre aux DTO renvoyés par l'API. */
public final class OffreConvertisseur {

    private OffreConvertisseur() {
    }

    /** Résumé utilisé dans la liste paginée (sans la description). */
    public static OffreResumeReponse versResume(Offre offre) {
        return new OffreResumeReponse(
                offre.getId(),
                offre.getTitre(),
                offre.getTypeContrat(),
                offre.getOrganisation(),
                offre.getDateLimite(),
                offre.getDatePublication(),
                StatutAffiche.de(offre),
                offre.getLieu(),
                offre.getDuree(),
                offre.getContrat(),
                List.copyOf(offre.getMissions()),
                offre.getLienSite(),
                offre.getEmailContact(),
                offre.aUnPdf(),
                offre.getDateCloture());
    }

    public static OffreReponse versReponse(Offre offre) {
        return new OffreReponse(
                offre.getId(),
                offre.getTitre(),
                offre.getOrganisation(),
                offre.getTypeContrat(),
                offre.getDescription(),
                offre.getCompetencesRequises(),
                offre.contactAffiche(),
                offre.getDatePublication(),
                offre.getDateLimite(),
                StatutAffiche.de(offre),
                offre.getFormations().stream()
                        .map(formation -> formation.getId())
                        .collect(Collectors.toUnmodifiableSet()),
                offre.getLieu(),
                offre.getDuree(),
                offre.getContrat(),
                List.copyOf(offre.getMissions()),
                offre.getLienSite(),
                offre.getEmailContact(),
                offre.aUnPdf(),
                offre.getDateCloture());
    }
}
