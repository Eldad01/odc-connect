package com.odc.backend.convertisseur;

import com.odc.backend.dto.NotificationReponse;
import com.odc.backend.dto.NotificationUtilisateurReponse;
import com.odc.backend.dto.ParametresNotificationReponse;
import com.odc.backend.entite.Notification;
import com.odc.backend.entite.ParametresNotification;

/** Passe des entités de notification aux DTO renvoyés par l'API. */
public final class NotificationConvertisseur {

    private NotificationConvertisseur() {
    }

    public static NotificationReponse versReponse(Notification notification) {
        return new NotificationReponse(notification.getId(), notification.getType(), notification.getDateEnvoi(),
                notification.getOffre().getId(), notification.getOffre().getTitre());
    }

    /** Notification de GET /notifications : offre ou messagerie. */
    public static NotificationUtilisateurReponse versReponseUtilisateur(Notification notification) {
        Long offreId = notification.getOffre() == null ? null : notification.getOffre().getId();
        String titreOffre = notification.getOffre() == null ? null : notification.getOffre().getTitre();
        Long conversationId = notification.getConversation() == null ? null : notification.getConversation().getId();
        return new NotificationUtilisateurReponse(notification.getId(), notification.getType(), notification.isLue(),
                notification.getDateEnvoi(), offreId, titreOffre,
                PersonneConvertisseur.versReponse(notification.getUtilisateurLie()), conversationId);
    }

    public static ParametresNotificationReponse versReponse(ParametresNotification parametres) {
        return new ParametresNotificationReponse(parametres.isNotificationsActives(), parametres.isRappelsActifs());
    }
}