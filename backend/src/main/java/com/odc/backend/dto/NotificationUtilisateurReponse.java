package com.odc.backend.dto;

import java.time.LocalDateTime;

import com.odc.backend.entite.TypeNotification;

/**
 * Une notification de GET /notifications. Pour une offre : offreId et
 * titreOffre ; « personne » est l'acteur (qui a écrit, mentionné, organisé…,
 * jamais son e-mail) ; pour un message : la conversation. Lot 9 : groupe,
 * publication, commentaire, événement et signalement concernés, et lienVisio
 * pour INSCRIPTION_EVENEMENT (seulement si la personne est encore inscrite).
 * Lot 10 : motif du refus pour ADHESION_REFUSEE (s'il y en a un).
 * Les champs sans objet valent null.
 */
public record NotificationUtilisateurReponse(Long id, TypeNotification type, boolean lue,
        LocalDateTime dateEnvoi, Long offreId, String titreOffre, PersonneReponse personne,
        Long conversationId, GroupeCourtReponse groupe, ElementNotificationReponse publication,
        ElementNotificationReponse commentaire, EvenementNotificationReponse evenement, Long signalementId,
        String lienVisio, String motif) {

    /** Forme du lot 9, sans motif. */
    public NotificationUtilisateurReponse(Long id, TypeNotification type, boolean lue, LocalDateTime dateEnvoi,
            Long offreId, String titreOffre, PersonneReponse personne, Long conversationId,
            GroupeCourtReponse groupe, ElementNotificationReponse publication, ElementNotificationReponse commentaire,
            EvenementNotificationReponse evenement, Long signalementId, String lienVisio) {
        this(id, type, lue, dateEnvoi, offreId, titreOffre, personne, conversationId, groupe, publication,
                commentaire, evenement, signalementId, lienVisio, null);
    }

    /** Forme d'avant le lot 9 (offres et messagerie). */
    public NotificationUtilisateurReponse(Long id, TypeNotification type, boolean lue, LocalDateTime dateEnvoi,
            Long offreId, String titreOffre, PersonneReponse personne, Long conversationId) {
        this(id, type, lue, dateEnvoi, offreId, titreOffre, personne, conversationId, null, null, null, null, null,
                null);
    }
}
