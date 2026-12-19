package com.odc.backend.service;

import java.time.LocalDateTime;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.convertisseur.NotificationConvertisseur;
import com.odc.backend.depot.NotificationDepot;
import com.odc.backend.depot.OffreDepot;
import com.odc.backend.depot.ParametresNotificationDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.NotificationReponse;
import com.odc.backend.dto.ParametresNotificationReponse;
import com.odc.backend.dto.ParametresNotificationRequete;
import com.odc.backend.entite.Notification;
import com.odc.backend.entite.Offre;
import com.odc.backend.entite.ParametresNotification;
import com.odc.backend.entite.StatutOffre;
import com.odc.backend.entite.TypeNotification;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.RessourceIntrouvableException;

/** Notifications des participants (US 05). */
@Service
public class ServiceNotification {

    private static final Logger journal = LoggerFactory.getLogger(ServiceNotification.class);

    private final OffreDepot offreDepot;
    private final UtilisateurDepot utilisateurDepot;
    private final NotificationDepot notificationDepot;
    private final ParametresNotificationDepot parametresDepot;
    private final ServiceEmail serviceEmail;

    public ServiceNotification(OffreDepot offreDepot, UtilisateurDepot utilisateurDepot,
            NotificationDepot notificationDepot, ParametresNotificationDepot parametresDepot,
            ServiceEmail serviceEmail) {
        this.offreDepot = offreDepot;
        this.utilisateurDepot = utilisateurDepot;
        this.notificationDepot = notificationDepot;
        this.parametresDepot = parametresDepot;
        this.serviceEmail = serviceEmail;
    }

    /**
     * Prévient les participants concernés par une offre qui vient d'être publiée.
     */
    @Transactional
    public void notifierNouvelleOffre(Long offreId) {
        Offre offre = offreDepot.findById(offreId).orElse(null);
        if (offre == null || !estOuverte(offre)) {
            return;
        }
        List<Utilisateur> destinataires = utilisateurDepot.trouverDestinatairesNouvelleOffre(offreId);
        notificationDepot.saveAll(destinataires.stream()
                .map(participant -> new Notification(participant, offre, TypeNotification.NOUVELLE_OFFRE))
                .toList());
        for (Utilisateur participant : destinataires) {
            serviceEmail.envoyerNouvelleOffre(participant, offre);
        }
        journal.info("Offre {} : {} participant(s) notifie(s)", offreId, destinataires.size());
    }

    /** « Mes notifications » : la plus récente d'abord (US 05). */
    @Transactional(readOnly = true)
    public Page<NotificationReponse> listerPourParticipant(Long participantId, Pageable pageable) {
        return notificationDepot.findByParticipantIdOrderByDateEnvoiDesc(participantId, pageable)
                .map(NotificationConvertisseur::versReponse);
    }

    /** Réglages du participant ; tout est activé tant qu'il n'a rien modifié. */
    @Transactional(readOnly = true)
    public ParametresNotificationReponse lireParametres(Long participantId) {
        return parametresDepot.findById(participantId)
                .map(NotificationConvertisseur::versReponse)
                .orElse(new ParametresNotificationReponse(true, true));
    }

    /** Modifie un réglage ou les deux, séparément (point I 4). */
    @Transactional
    public ParametresNotificationReponse modifierParametres(Long participantId,
            ParametresNotificationRequete requete) {
        ParametresNotification parametres = parametresDepot.findById(participantId)
                .orElseGet(() -> new ParametresNotification(utilisateurDepot.findById(participantId)
                        .orElseThrow(() -> new RessourceIntrouvableException("Participant introuvable."))));
        if (requete.notificationsActives() != null) {
            parametres.setNotificationsActives(requete.notificationsActives());
        }
        if (requete.rappelsActifs() != null) {
            parametres.setRappelsActifs(requete.rappelsActifs());
        }
        return NotificationConvertisseur.versReponse(parametresDepot.save(parametres));
    }

    /**
     * Une offre clôturée ou expirée n'est jamais présentée comme ouverte (RG 06).
     */
    private boolean estOuverte(Offre offre) {
        return offre.getStatut() == StatutOffre.ACTIVE
                && (offre.getDateLimite() == null || offre.getDateLimite().isAfter(LocalDateTime.now()));
    }
}