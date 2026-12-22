package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.NotificationDepot;
import com.odc.backend.depot.OffreDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.NotificationReponse;
import com.odc.backend.dto.ParametresNotificationReponse;
import com.odc.backend.dto.ParametresNotificationRequete;
import com.odc.backend.entite.Notification;
import com.odc.backend.entite.Offre;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.TypeNotification;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.RessourceIntrouvableException;
import com.odc.backend.service.ServiceNotification;

/**
 * « Mes notifications » et paramètres de notification (US 05), sur une vraie
 * base.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class NotificationsParticipantTest {

    @Autowired
    private ServiceNotification serviceNotification;
    @Autowired
    private UtilisateurDepot utilisateurDepot;
    @Autowired
    private OffreDepot offreDepot;
    @Autowired
    private NotificationDepot notificationDepot;

    @Test
    void listeSesNotificationsLaPlusRecenteDAbord() {
        Utilisateur awa = utilisateur("awa", Role.PARTICIPANT);
        Utilisateur ben = utilisateur("ben", Role.PARTICIPANT);
        Offre ancienne = offre("Offre ancienne");
        Offre recente = offre("Offre récente");
        notification(awa, ancienne, LocalDateTime.now().minusDays(2));
        notification(awa, recente, LocalDateTime.now().minusHours(1));
        notification(ben, recente, LocalDateTime.now()); // celle de Ben ne doit pas apparaître

        List<NotificationReponse> liste = serviceNotification
                .listerPourParticipant(awa.getId(), PageRequest.of(0, 20)).getContent();

        assertThat(liste).extracting(NotificationReponse::titreOffre)
                .containsExactly("Offre récente", "Offre ancienne");
    }

    @Test
    void toutEstActiveParDefaut() {
        Utilisateur awa = utilisateur("awa", Role.PARTICIPANT);

        assertThat(serviceNotification.lireParametres(awa.getId()))
                .isEqualTo(new ParametresNotificationReponse(true, true));
    }

    @Test
    void modifieUnReglageSansToucherALAutre() {
        Utilisateur awa = utilisateur("awa", Role.PARTICIPANT);

        serviceNotification.modifierParametres(awa.getId(), new ParametresNotificationRequete(false, null));

        assertThat(serviceNotification.lireParametres(awa.getId()))
                .isEqualTo(new ParametresNotificationReponse(false, true));
    }

    @Test
    void participantInconnu() {
        assertThatThrownBy(() -> serviceNotification.modifierParametres(999_999L,
                new ParametresNotificationRequete(false, null)))
                .isInstanceOf(RessourceIntrouvableException.class);
    }

    /** Crée un utilisateur actif. */
    private Utilisateur utilisateur(String prenom, Role role) {
        return utilisateurDepot.save(new Utilisateur("Test", prenom, prenom + "@exemple.com", role,
                StatutCompte.ACTIF));
    }

    /**
     * Crée une offre ; l'administrateur auteur est créé la première fois seulement.
     */
    private Offre offre(String titre) {
        Utilisateur admin = utilisateurDepot.findByEmailIgnoreCase("admin@exemple.com")
                .orElseGet(() -> utilisateur("admin", Role.ADMIN));
        return offreDepot.save(new Offre(titre, "Orange", "STAGE", "Description", "Java", "rh@exemple.com", admin));
    }

    /**
     * Enregistre une notification avec une date précise, pour pouvoir vérifier
     * l'ordre.
     */
    private void notification(Utilisateur participant, Offre offre, LocalDateTime date) {
        Notification notification = new Notification(participant, offre, TypeNotification.NOUVELLE_OFFRE);
        notification.setDateEnvoi(date);
        notificationDepot.saveAndFlush(notification);
    }
}