package com.odc.backend.convertisseur;

import com.odc.backend.dto.ElementNotificationReponse;
import com.odc.backend.dto.EvenementNotificationReponse;
import com.odc.backend.dto.GroupeCourtReponse;
import com.odc.backend.dto.NotificationReponse;
import com.odc.backend.dto.NotificationUtilisateurReponse;
import com.odc.backend.dto.ParametresNotificationReponse;
import com.odc.backend.entite.Commentaire;
import com.odc.backend.entite.Notification;
import com.odc.backend.entite.Publication;
import com.odc.backend.entite.ParametresNotification;

/** Passe des entités de notification aux DTO renvoyés par l'API. */
public final class NotificationConvertisseur {

    private NotificationConvertisseur() {
    }

    public static NotificationReponse versReponse(Notification notification) {
        return new NotificationReponse(notification.getId(), notification.getType(), notification.getDateEnvoi(),
                notification.getOffre().getId(), notification.getOffre().getTitre());
    }

    /** Longueur maximale de l'extrait d'une publication ou d'un commentaire. */
    static final int LONGUEUR_EXTRAIT = 120;

    /** Notification de GET /notifications, sans lien Visio. */
    public static NotificationUtilisateurReponse versReponseUtilisateur(Notification notification) {
        return versReponseUtilisateur(notification, null);
    }

    /** Notification de GET /notifications : offre, messagerie, communauté ; lienVisio déjà vérifié par l'appelant. */
    public static NotificationUtilisateurReponse versReponseUtilisateur(Notification notification, String lienVisio) {
        Long offreId = notification.getOffre() == null ? null : notification.getOffre().getId();
        String titreOffre = notification.getOffre() == null ? null : notification.getOffre().getTitre();
        Long conversationId = notification.getConversation() == null ? null : notification.getConversation().getId();
        GroupeCourtReponse groupe = notification.getGroupe() == null ? null
                : new GroupeCourtReponse(notification.getGroupe().getId(), notification.getGroupe().getIntitule());
        EvenementNotificationReponse evenement = notification.getTitre() == null ? null
                : notification.getEvenement() == null
                        ? new EvenementNotificationReponse(null, notification.getTitre(), null)
                        : new EvenementNotificationReponse(notification.getEvenement().getId(),
                                notification.getEvenement().getTitre(), notification.getEvenement().getDebut());
        return new NotificationUtilisateurReponse(notification.getId(), notification.getType(), notification.isLue(),
                notification.getDateEnvoi(), offreId, titreOffre,
                PersonneConvertisseur.versReponse(notification.getUtilisateurLie()), conversationId, groupe,
                publication(notification.getPublication()), commentaire(notification.getCommentaire()), evenement,
                notification.getSignalementId(), lienVisio,
                notification.getDemandeAdhesion() == null ? null : notification.getDemandeAdhesion().getMotifRefus());
    }

    private static ElementNotificationReponse publication(Publication publication) {
        if (publication == null) {
            return null;
        }
        String texte = publication.getTitre() != null ? publication.getTitre() : publication.getTexte();
        return new ElementNotificationReponse(publication.getId(), extrait(texte));
    }

    /** Un commentaire supprimé n'a plus d'extrait. */
    private static ElementNotificationReponse commentaire(Commentaire commentaire) {
        if (commentaire == null) {
            return null;
        }
        return new ElementNotificationReponse(commentaire.getId(),
                commentaire.estSupprime() ? null : extrait(commentaire.getTexte()));
    }

    private static String extrait(String texte) {
        if (texte == null || texte.length() <= LONGUEUR_EXTRAIT) {
            return texte;
        }
        return texte.substring(0, LONGUEUR_EXTRAIT - 1).stripTrailing() + "…";
    }

    public static ParametresNotificationReponse versReponse(ParametresNotification parametres) {
        return new ParametresNotificationReponse(parametres.isNotificationsActives(), parametres.isRappelsActifs());
    }
}