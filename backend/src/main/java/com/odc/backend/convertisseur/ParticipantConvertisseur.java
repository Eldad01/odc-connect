package com.odc.backend.convertisseur;

import com.odc.backend.dto.ParticipantReponse;
import com.odc.backend.entite.Utilisateur;

/** Passe de l'entité Utilisateur au DTO ParticipantReponse. */
public final class ParticipantConvertisseur {

    private ParticipantConvertisseur() {
    }

    public static ParticipantReponse versReponse(Utilisateur participant) {
        return new ParticipantReponse(
                participant.getId(),
                participant.getNom(),
                participant.getPrenom(),
                participant.getEmail(),
                participant.getStatut(),
                participant.getTelephone());
    }
}
