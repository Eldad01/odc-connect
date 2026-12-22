package com.odc.backend.convertisseur;

import com.odc.backend.dto.CandidatureReponse;
import com.odc.backend.entite.Candidature;
import com.odc.backend.entite.Offre;

/** Passe de l'entité Candidature au DTO renvoyé par l'API. */
public final class CandidatureConvertisseur {

    private CandidatureConvertisseur() {
    }

    public static CandidatureReponse versReponse(Candidature candidature) {
        Offre offre = candidature.getOffre();
        return new CandidatureReponse(offre.getId(), offre.getTitre(), offre.getOrganisation(),
                StatutAffiche.de(offre), candidature.getDateCandidature());
    }
}