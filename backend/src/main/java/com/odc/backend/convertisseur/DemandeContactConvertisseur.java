package com.odc.backend.convertisseur;

import com.odc.backend.dto.DemandeContactReponse;
import com.odc.backend.entite.DemandeContact;

/** Passe d'une demande de contact au DTO renvoyé par l'API. */
public final class DemandeContactConvertisseur {

    private DemandeContactConvertisseur() {
    }

    public static DemandeContactReponse versReponse(DemandeContact demande) {
        return new DemandeContactReponse(demande.getId(), PersonneConvertisseur.versReponse(demande.getDemandeur()),
                PersonneConvertisseur.versReponse(demande.getDestinataire()), demande.getStatut(),
                demande.getDateDemande(), demande.getDateReponse());
    }
}
