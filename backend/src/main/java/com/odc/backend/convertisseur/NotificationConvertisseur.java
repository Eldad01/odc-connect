package com.odc.backend.convertisseur;

import com.odc.backend.dto.NotificationReponse;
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

    public static ParametresNotificationReponse versReponse(ParametresNotification parametres) {
        return new ParametresNotificationReponse(parametres.isNotificationsActives(), parametres.isRappelsActifs());
    }
}