package com.odc.backend.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.convertisseur.NotificationConvertisseur;
import com.odc.backend.depot.NotificationDepot;
import com.odc.backend.dto.NotificationUtilisateurReponse;
import com.odc.backend.entite.Notification;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.RessourceIntrouvableException;

/**
 * Centre de notifications de tout utilisateur connecté (ADMIN et PARTICIPANT) :
 * offres et messagerie, avec l'état lu ou non lu.
 */
@Service
public class ServiceCentreNotifications {

    private final NotificationDepot notificationDepot;
    private final VersionsMessagerie versions;

    public ServiceCentreNotifications(NotificationDepot notificationDepot, VersionsMessagerie versions) {
        this.notificationDepot = notificationDepot;
        this.versions = versions;
    }

    /** Ses notifications, la plus récente d'abord ; seulement les non lues si demandé. */
    @Transactional(readOnly = true)
    public Page<NotificationUtilisateurReponse> lister(Utilisateur utilisateur, boolean nonLues, Pageable pageable) {
        // L'ordre est imposé (la plus récente d'abord) : un tri demandé par le client est ignoré.
        Pageable page = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
        Page<Notification> notifications = nonLues
                ? notificationDepot.findByParticipantIdAndLueFalseOrderByDateEnvoiDescIdDesc(utilisateur.getId(), page)
                : notificationDepot.findByParticipantIdOrderByDateEnvoiDescIdDesc(utilisateur.getId(), page);
        return notifications.map(NotificationConvertisseur::versReponseUtilisateur);
    }

    /** Nombre de notifications non lues (badge). */
    @Transactional(readOnly = true)
    public long compterNonLues(Utilisateur utilisateur) {
        return notificationDepot.countByParticipantIdAndLueFalse(utilisateur.getId());
    }

    /** Marque une de ses notifications lue ; 404 si elle n'existe pas ou n'est pas à lui. */
    @Transactional
    public NotificationUtilisateurReponse marquerLue(Utilisateur utilisateur, Long notificationId) {
        Notification notification = notificationDepot.findByIdAndParticipantId(notificationId, utilisateur.getId())
                .orElseThrow(() -> new RessourceIntrouvableException("Notification introuvable."));
        notification.setLue(true);
        return NotificationConvertisseur.versReponseUtilisateur(notification);
    }

    /** Marque lues toutes ses notifications ; renvoie le nombre de notifications modifiées. */
    @Transactional
    public int toutMarquerLu(Utilisateur utilisateur) {
        int nombre = notificationDepot.marquerToutesLues(utilisateur.getId());
        // Mise à jour groupée : la version de son état change après la validation.
        versions.utilisateurModifie(utilisateur.getId());
        return nombre;
    }
}
