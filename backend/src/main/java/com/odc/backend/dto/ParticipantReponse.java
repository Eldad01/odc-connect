package com.odc.backend.dto;

import com.odc.backend.entite.StatutCompte;

/**
 * Participant renvoyé par l'API, aux routes de l'administrateur seulement : seul
 * l'administrateur voit le téléphone en clair (null s'il n'est pas renseigné).
 */
public record ParticipantReponse(Long id, String nom, String prenom, String email, StatutCompte statut,
        String telephone) {

    /** Participant sans téléphone connu. */
    public ParticipantReponse(Long id, String nom, String prenom, String email, StatutCompte statut) {
        this(id, nom, prenom, email, statut, null);
    }
}
