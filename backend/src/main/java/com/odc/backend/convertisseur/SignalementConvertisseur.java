package com.odc.backend.convertisseur;

import com.odc.backend.dto.CibleSignalement;
import com.odc.backend.dto.SignalementReponse;
import com.odc.backend.entite.Message;
import com.odc.backend.entite.Signalement;

/** Passe d'un signalement au DTO renvoyé par l'API. */
public final class SignalementConvertisseur {

    /** Longueur maximale de l'extrait du message signalé. */
    static final int LONGUEUR_EXTRAIT = 100;

    private SignalementConvertisseur() {
    }

    /** Signalement non prioritaire (ou dont la priorité n'a pas été calculée). */
    public static SignalementReponse versReponse(Signalement signalement) {
        return versReponse(signalement, false);
    }

    public static SignalementReponse versReponse(Signalement signalement, boolean prioritaire) {
        Message message = signalement.getMessage();
        String extrait = message == null ? null : extrait(MessageConvertisseur.texte(message));
        return new SignalementReponse(signalement.getId(), PersonneConvertisseur.versReponse(signalement.getAuteur()),
                message == null ? CibleSignalement.MEMBRE : CibleSignalement.MESSAGE,
                message == null ? null : message.getId(),
                message == null ? null : message.getConversation().getId(), extrait,
                message == null ? null : PersonneConvertisseur.versReponse(message.getExpediteur()),
                PersonneConvertisseur.versReponse(signalement.getMembre()), signalement.getMotif(),
                signalement.getStatut(), signalement.getDateSignalement(),
                PersonneConvertisseur.versReponse(signalement.getTraitePar()), signalement.getDateTraitement(),
                signalement.getCategorie(), signalement.getCategorie().getLibelle(), prioritaire);
    }

    public static String extrait(String texte) {
        return texte.length() <= LONGUEUR_EXTRAIT ? texte : texte.substring(0, LONGUEUR_EXTRAIT - 1) + "…";
    }
}
