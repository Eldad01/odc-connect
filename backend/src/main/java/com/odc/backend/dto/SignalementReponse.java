package com.odc.backend.dto;

import java.time.LocalDateTime;

import com.odc.backend.entite.CategorieSignalement;
import com.odc.backend.entite.StatutSignalement;

/**
 * Un signalement, sans adresse e-mail. Cible MESSAGE : messageId,
 * conversationId, extraitMessage et auteurMessage ; cible MEMBRE : membre. Les
 * champs sans objet valent null. Lot 10 : categorie (motif choisi), son
 * libellé, et prioritaire (signalement ouvert à traiter en premier) ; motif
 * garde le texte saisi, ou le libellé s'il n'y en a pas.
 */
public record SignalementReponse(Long id, PersonneReponse auteur, CibleSignalement cible, Long messageId,
        Long conversationId, String extraitMessage, PersonneReponse auteurMessage, PersonneReponse membre,
        String motif, StatutSignalement statut, LocalDateTime dateSignalement, PersonneReponse traitePar,
        LocalDateTime dateTraitement, CategorieSignalement categorie, String libelleCategorie,
        boolean prioritaire) {

    /** Forme d'avant le lot 10. */
    public SignalementReponse(Long id, PersonneReponse auteur, CibleSignalement cible, Long messageId,
            Long conversationId, String extraitMessage, PersonneReponse auteurMessage, PersonneReponse membre,
            String motif, StatutSignalement statut, LocalDateTime dateSignalement, PersonneReponse traitePar,
            LocalDateTime dateTraitement) {
        this(id, auteur, cible, messageId, conversationId, extraitMessage, auteurMessage, membre, motif, statut,
                dateSignalement, traitePar, dateTraitement, CategorieSignalement.AUTRE,
                CategorieSignalement.AUTRE.getLibelle(), false);
    }
}
