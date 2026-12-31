package com.odc.backend.service;

import java.util.List;
import java.util.Set;
import java.util.HashSet;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.convertisseur.NotificationConvertisseur;
import com.odc.backend.depot.InscriptionEvenementDepot;
import com.odc.backend.depot.NotificationDepot;
import com.odc.backend.dto.NotificationUtilisateurReponse;
import com.odc.backend.entite.CategorieNotification;
import com.odc.backend.entite.Notification;
import com.odc.backend.entite.TypeNotification;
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
    private final InscriptionEvenementDepot inscriptionDepot;

    public ServiceCentreNotifications(NotificationDepot notificationDepot, VersionsMessagerie versions,
            InscriptionEvenementDepot inscriptionDepot) {
        this.notificationDepot = notificationDepot;
        this.versions = versions;
        this.inscriptionDepot = inscriptionDepot;
    }

    /** Ses notifications, la plus récente d'abord ; seulement les non lues si demandé. */
    @Transactional(readOnly = true)
    public Page<NotificationUtilisateurReponse> lister(Utilisateur utilisateur, boolean nonLues, Pageable pageable) {
        return lister(utilisateur, nonLues, null, pageable);
    }

    /**
     * Ses notifications, la plus récente d'abord, d'une catégorie si demandé ;
     * seulement les non lues si demandé. Le lien Visio d'une confirmation
     * d'inscription n'est donné que si la personne est encore inscrite (une
     * requête pour toute la page).
     */
    @Transactional(readOnly = true)
    public Page<NotificationUtilisateurReponse> lister(Utilisateur utilisateur, boolean nonLues,
            CategorieNotification categorie, Pageable pageable) {
        // L'ordre est imposé (la plus récente d'abord) : un tri demandé par le client est ignoré.
        Pageable page = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
        Page<Notification> notifications;
        if (categorie != null) {
            notifications = notificationDepot.parTypes(utilisateur.getId(), categorie.types(), nonLues, page);
        } else if (nonLues) {
            notifications = notificationDepot.findByParticipantIdAndLueFalseOrderByDateEnvoiDescIdDesc(
                    utilisateur.getId(), page);
        } else {
            notifications = notificationDepot.findByParticipantIdOrderByDateEnvoiDescIdDesc(utilisateur.getId(), page);
        }
        List<Long> evenementsConfirmes = notifications.stream()
                .filter(n -> n.getType() == TypeNotification.INSCRIPTION_EVENEMENT && n.getEvenement() != null)
                .map(n -> n.getEvenement().getId()).distinct().toList();
        Set<Long> inscrit = evenementsConfirmes.isEmpty() ? Set.of()
                : new HashSet<>(inscriptionDepot.mesInscriptions(utilisateur.getId(), evenementsConfirmes));
        return notifications.map(n -> NotificationConvertisseur.versReponseUtilisateur(n,
                n.getType() == TypeNotification.INSCRIPTION_EVENEMENT && n.getEvenement() != null
                        && inscrit.contains(n.getEvenement().getId()) ? n.getEvenement().getLienVisio() : null));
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
