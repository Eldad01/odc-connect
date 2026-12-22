package com.odc.backend.convertisseur;

import java.util.List;

import com.odc.backend.dto.ParcoursReponse;
import com.odc.backend.dto.PeriodeParcoursReponse;
import com.odc.backend.entite.Parcours;
import com.odc.backend.entite.PeriodeParcours;

/** Passe des entites Parcours et PeriodeParcours aux DTO renvoyes par l'API. */
public final class ParcoursConvertisseur {

    private ParcoursConvertisseur() {
    }

    public static ParcoursReponse versReponse(Parcours parcours, List<PeriodeParcours> periodes) {
        return new ParcoursReponse(
                parcours.getId(),
                FormationConvertisseur.versReponse(parcours.getFormation()),
                periodes.stream().map(ParcoursConvertisseur::versReponse).toList());
    }

    public static PeriodeParcoursReponse versReponse(PeriodeParcours periode) {
        return new PeriodeParcoursReponse(
                periode.getId(),
                periode.getDateDebut(),
                periode.getDateFin(),
                periode.getStatut(),
                periode.isCertificatObtenu(),
                periode.getVerification(),
                periode.getMotifRefus(),
                periode.getDateDeclaration());
    }
}
