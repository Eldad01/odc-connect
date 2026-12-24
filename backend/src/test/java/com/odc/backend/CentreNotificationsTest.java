package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.odc.backend.depot.NotificationDepot;
import com.odc.backend.depot.OffreDepot;
import com.odc.backend.entite.Notification;
import com.odc.backend.entite.Offre;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.TypeNotification;
import com.odc.backend.entite.Utilisateur;

/** GET /notifications, GET /notifications/non-lues, PATCH /notifications/{id}/lue, POST /notifications/tout-lire. */
class CentreNotificationsTest extends BaseMessagerieTest {

    @Autowired
    private NotificationDepot notificationDepot;
    @Autowired
    private OffreDepot offreDepot;

    @Test
    void listeSesNotificationsLaPlusRecenteDAbordSansAdresseEmail() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        Utilisateur chef = admin("Chef");
        Offre offre = offre("Stage Java", chef);
        notification(new Notification(awa, offre, TypeNotification.NOUVELLE_OFFRE), 3, true);
        notification(new Notification(awa, TypeNotification.DEMANDE_CONTACT, ben, null), 1, false);
        notification(new Notification(ben, TypeNotification.DEMANDE_CONTACT, awa, null), 0, false);

        String json = mockMvc.perform(get("/notifications").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].type").value("DEMANDE_CONTACT"))
                .andExpect(jsonPath("$.content[0].lue").value(false))
                .andExpect(jsonPath("$.content[0].personne.id").value(ben.getId()))
                .andExpect(jsonPath("$.content[0].personne.prenom").value("Ben"))
                .andExpect(jsonPath("$.content[0].offreId").doesNotExist())
                .andExpect(jsonPath("$.content[1].type").value("NOUVELLE_OFFRE"))
                .andExpect(jsonPath("$.content[1].lue").value(true))
                .andExpect(jsonPath("$.content[1].titreOffre").value("Stage Java"))
                .andExpect(jsonPath("$.content[1].personne").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        assertThat(json).doesNotContain("@exemple.com");
    }

    @Test
    void unAdministrateurAAussiSesNotifications() throws Exception {
        Utilisateur chef = admin("Chef");
        Utilisateur awa = participant("Awa");
        notification(new Notification(chef, TypeNotification.NOUVEAU_MESSAGE, awa, null), 0, false);

        mockMvc.perform(get("/notifications").with(connecte(chef)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].type").value("NOUVEAU_MESSAGE"));
        mockMvc.perform(get("/notifications/non-lues").with(connecte(chef)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value(1));
    }

    @Test
    void filtreLesNonLuesEtLesCompte() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        notification(new Notification(awa, TypeNotification.DEMANDE_CONTACT, ben, null), 2, true);
        notification(new Notification(awa, TypeNotification.DEMANDE_ACCEPTEE, ben, null), 1, false);
        notification(new Notification(awa, TypeNotification.NOUVEAU_MESSAGE, ben, null), 0, false);

        mockMvc.perform(get("/notifications").param("nonLues", "true").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].type").value("NOUVEAU_MESSAGE"))
                .andExpect(jsonPath("$.content[1].type").value("DEMANDE_ACCEPTEE"));
        mockMvc.perform(get("/notifications/non-lues").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value(2));
    }

    @Test
    void marqueUneDeSesNotificationsLue() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        Notification notification = notification(
                new Notification(awa, TypeNotification.DEMANDE_CONTACT, ben, null), 0, false);

        mockMvc.perform(patch("/notifications/{id}/lue", notification.getId()).with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lue").value(true));
        mockMvc.perform(get("/notifications/non-lues").with(connecte(awa)))
                .andExpect(jsonPath("$.nombre").value(0));
    }

    @Test
    void neMarquePasLaNotificationDUnAutre() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        Notification deBen = notification(new Notification(ben, TypeNotification.DEMANDE_CONTACT, awa, null), 0, false);

        mockMvc.perform(patch("/notifications/{id}/lue", deBen.getId()).with(connecte(awa)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404));
        mockMvc.perform(patch("/notifications/{id}/lue", 999999).with(connecte(awa)))
                .andExpect(status().isNotFound());
        synchroniser();
        assertThat(notificationDepot.findById(deBen.getId()).orElseThrow().isLue()).isFalse();
    }

    @Test
    void toutLireNeToucheQueSesNotifications() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        notification(new Notification(awa, TypeNotification.DEMANDE_CONTACT, ben, null), 1, false);
        notification(new Notification(awa, TypeNotification.NOUVEAU_MESSAGE, ben, null), 0, false);
        notification(new Notification(ben, TypeNotification.NOUVEAU_MESSAGE, awa, null), 0, false);

        mockMvc.perform(post("/notifications/tout-lire").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value(2));
        mockMvc.perform(get("/notifications/non-lues").with(connecte(awa)))
                .andExpect(jsonPath("$.nombre").value(0));
        mockMvc.perform(get("/notifications/non-lues").with(connecte(ben)))
                .andExpect(jsonPath("$.nombre").value(1));
    }

    @Test
    void mesNotificationsGardeSeulementLesOffres() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        Offre offre = offre("Stage Java", admin("Chef"));
        notification(new Notification(awa, offre, TypeNotification.NOUVELLE_OFFRE), 1, false);
        notification(new Notification(awa, TypeNotification.DEMANDE_CONTACT, ben, null), 0, false);

        mockMvc.perform(get("/moi/notifications").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].titreOffre").value("Stage Java"));
    }

    @Test
    void sansJetonRetourne401() throws Exception {
        mockMvc.perform(get("/notifications"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    void unCompteSuspenduEstRefuse() throws Exception {
        Utilisateur suspendu = utilisateur("Sam", "Suspendu", Role.PARTICIPANT, StatutCompte.SUSPENDU_INACTIF);

        mockMvc.perform(get("/notifications").with(connecte(suspendu)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
    }

    private Offre offre(String titre, Utilisateur auteur) {
        return offreDepot.save(new Offre(titre, "Orange", "STAGE", "Description", "Java", "rh@orange.com", auteur));
    }

    /** Enregistre une notification envoyée il y a « heures » heures. */
    private Notification notification(Notification notification, int heures, boolean lue) {
        notification.setDateEnvoi(LocalDateTime.now().minusHours(heures));
        notification.setLue(lue);
        return notificationDepot.save(notification);
    }
}
