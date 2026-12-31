package com.odc.backend.service;

import java.util.function.Consumer;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.ParametresNotificationDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.PreferencesNotificationReponse;
import com.odc.backend.dto.PreferencesNotificationRequete;
import com.odc.backend.entite.ParametresNotification;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.RessourceIntrouvableException;

/**
 * GET et PATCH /notifications/preferences (tout utilisateur connecté, ADMIN
 * compris). Les réglages sont les mêmes que ceux de
 * /moi/parametres-notification (table parametres_notification) et de
 * /messagerie/parametres (confirmation de lecture) : les anciennes routes
 * voient les changements faits ici, et inversement. Sans ligne de réglages
 * (par exemple un administrateur), les valeurs par défaut s'appliquent ; la
 * ligne est créée au premier changement.
 */
@Service
public class ServicePreferencesNotification {

    private final ParametresNotificationDepot parametresDepot;
    private final UtilisateurDepot utilisateurDepot;
    private final ServiceMessages serviceMessages;

    public ServicePreferencesNotification(ParametresNotificationDepot parametresDepot,
            UtilisateurDepot utilisateurDepot, ServiceMessages serviceMessages) {
        this.parametresDepot = parametresDepot;
        this.utilisateurDepot = utilisateurDepot;
        this.serviceMessages = serviceMessages;
    }

    @Transactional(readOnly = true)
    public PreferencesNotificationReponse lire(Utilisateur moi) {
        Utilisateur utilisateur = utilisateurDepot.findById(moi.getId())
                .orElseThrow(() -> new RessourceIntrouvableException("Utilisateur connecté introuvable."));
        ParametresNotification parametres = parametresDepot.findById(moi.getId())
                .orElseGet(() -> new ParametresNotification(utilisateur));
        return new PreferencesNotificationReponse(parametres.isNotificationsActives(), parametres.isRappelsActifs(),
                parametres.isCommentaires(), parametres.isMentions(), parametres.isMessagesPrives(),
                parametres.isEvenements(), parametres.isPublicationsGroupes(), utilisateur.isConfirmationLecture());
    }

    @Transactional
    public PreferencesNotificationReponse modifier(Utilisateur moi, PreferencesNotificationRequete requete) {
        ParametresNotification parametres = parametresDepot.findById(moi.getId())
                .orElseGet(() -> parametresDepot.save(
                        new ParametresNotification(utilisateurDepot.getReferenceById(moi.getId()))));
        appliquer(requete.offres(), parametres::setNotificationsActives);
        appliquer(requete.rappelsOffres(), parametres::setRappelsActifs);
        appliquer(requete.commentaires(), parametres::setCommentaires);
        appliquer(requete.mentions(), parametres::setMentions);
        appliquer(requete.messagesPrives(), parametres::setMessagesPrives);
        appliquer(requete.evenements(), parametres::setEvenements);
        appliquer(requete.publicationsGroupes(), parametres::setPublicationsGroupes);
        if (requete.confirmationLecture() != null) {
            // Même effet que PATCH /messagerie/parametres (badges et confirmations mis à jour).
            serviceMessages.modifierParametres(moi, requete.confirmationLecture());
        }
        parametresDepot.flush();
        return lire(moi);
    }

    private static void appliquer(Boolean valeur, Consumer<Boolean> reglage) {
        if (valeur != null) {
            reglage.accept(valeur);
        }
    }
}
