package com.odc.backend.convertisseur;

import com.odc.backend.dto.DemandeAdhesionReponse;
import com.odc.backend.dto.GroupeCourtReponse;
import com.odc.backend.entite.DemandeAdhesion;

/** Passe d'une demande d'adhésion au DTO renvoyé par l'API. */
public final class DemandeAdhesionConvertisseur {

    private DemandeAdhesionConvertisseur() {
    }

    public static DemandeAdhesionReponse versReponse(DemandeAdhesion demande) {
        return new DemandeAdhesionReponse(demande.getId(), PersonneConvertisseur.versReponse(demande.getDemandeur()),
                new GroupeCourtReponse(demande.getGroupe().getId(), demande.getGroupe().getIntitule()),
                FormationConvertisseur.versReponse(demande.getGroupe().getFormation()), demande.getMessage(),
                demande.getStatut(), demande.getDateDemande(), PersonneConvertisseur.versReponse(demande.getTraitePar()),
                demande.getDateTraitement(), demande.getMotifRefus());
    }
}
