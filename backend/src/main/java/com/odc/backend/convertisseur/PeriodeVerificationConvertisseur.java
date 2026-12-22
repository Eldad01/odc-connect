package com.odc.backend.convertisseur;

import java.util.List;

import com.odc.backend.dto.PeriodeParcoursReponse;
import com.odc.backend.dto.PeriodeVerificationReponse;
import com.odc.backend.entite.PeriodeParcours;
import com.odc.backend.entite.StatutVerification;

/**
 * Passe d'une PeriodeParcours (avec l'historique validé de son parcours) au DTO
 * renvoyé à l'administrateur pour la vérification (US 10).
 */
public final class PeriodeVerificationConvertisseur {

    private PeriodeVerificationConvertisseur() {
    }

    public static PeriodeVerificationReponse versReponse(PeriodeParcours periode,
            List<PeriodeParcours> periodesValidees) {
        List<PeriodeParcoursReponse> historique = periodesValidees.stream()
                .filter(p -> p.getVerification() == StatutVerification.VALIDE)
                .map(ParcoursConvertisseur::versReponse)
                .toList();
        return new PeriodeVerificationReponse(
                periode.getId(),
                periode.getParcours().getId(),
                FormationConvertisseur.versReponse(periode.getParcours().getFormation()),
                ParticipantConvertisseur.versReponse(periode.getParcours().getParticipant()),
                periode.getDateDebut(),
                periode.getDateFin(),
                periode.getStatut(),
                periode.isCertificatObtenu(),
                periode.getVerification(),
                periode.getMotifRefus(),
                periode.getDateDeclaration(),
                historique.isEmpty(),
                historique);
    }
}
