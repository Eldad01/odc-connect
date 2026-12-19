package com.odc.backend.service;

import java.time.LocalDateTime;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.NotificationDepot;
import com.odc.backend.depot.OffreDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Notification;
import com.odc.backend.entite.Offre;
import com.odc.backend.entite.StatutOffre;
import com.odc.backend.entite.TypeNotification;
import com.odc.backend.entite.Utilisateur;

/** Notifications des participants (US 05). */
@Service
public class ServiceNotification {

    private static final Logger journal = LoggerFactory.getLogger(ServiceNotification.class);

    private final OffreDepot offreDepot;
    private final UtilisateurDepot utilisateurDepot;
    private final NotificationDepot notificationDepot;
    private final ServiceEmail serviceEmail;

    public ServiceNotification(OffreDepot offreDepot, UtilisateurDepot utilisateurDepot,
            NotificationDepot notificationDepot, ServiceEmail serviceEmail) {
        this.offreDepot = offreDepot;
        this.utilisateurDepot = utilisateurDepot;
        this.notificationDepot = notificationDepot;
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

    /**
     * Une offre clôturée ou expirée n'est jamais présentée comme ouverte (RG 06).
     */
    private boolean estOuverte(Offre offre) {
        return offre.getStatut() == StatutOffre.ACTIVE
                && (offre.getDateLimite() == null || offre.getDateLimite().isAfter(LocalDateTime.now()));
    }
}