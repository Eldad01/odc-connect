package com.odc.backend;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.NotificationDepot;
import com.odc.backend.depot.OffreDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Notification;
import com.odc.backend.entite.Offre;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.TypeNotification;
import com.odc.backend.entite.Utilisateur;

/**
 * Endpoints /moi/notifications et /moi/parametres-notification (US 05), avec
 * PostgreSQL.
 */
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Import(TestcontainersConfiguration.class)
@Transactional
class NotificationsEndpointsTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UtilisateurDepot utilisateurDepot;
    @Autowired
    private OffreDepot offreDepot;
    @Autowired
    private NotificationDepot notificationDepot;

    @Test
    void listeSeulementSesNotificationsLaPlusRecenteDAbord() throws Exception {
        Utilisateur awa = utilisateur("awa", Role.PARTICIPANT);
        Utilisateur ben = utilisateur("ben", Role.PARTICIPANT);
        Offre ancienne = offre("Offre ancienne");
        Offre recente = offre("Offre récente");
        notification(awa, ancienne, LocalDateTime.now().minusDays(2));
        notification(awa, recente, LocalDateTime.now().minusHours(1));
        notification(ben, recente, LocalDateTime.now()); // celle de Ben ne doit pas apparaître

        mockMvc.perform(get("/moi/notifications").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].titreOffre").value("Offre récente"))
                .andExpect(jsonPath("$.content[1].titreOffre").value("Offre ancienne"));
    }

    @Test
    void lesDeuxReglagesSontActivesParDefaut() throws Exception {
        Utilisateur awa = utilisateur("awa", Role.PARTICIPANT);

        mockMvc.perform(get("/moi/parametres-notification").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.notificationsActives").value(true))
                .andExpect(jsonPath("$.rappelsActifs").value(true));
    }

    @Test
    void modifieUnReglageSansToucherALAutre() throws Exception {
        Utilisateur awa = utilisateur("awa", Role.PARTICIPANT);

        mockMvc.perform(patch("/moi/parametres-notification")
                .with(connecte(awa))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"rappelsActifs\": false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.notificationsActives").value(true))
                .andExpect(jsonPath("$.rappelsActifs").value(false));
    }

    @Test
    void refuseUneModificationSansCorps() throws Exception {
        Utilisateur awa = utilisateur("awa", Role.PARTICIPANT);

        mockMvc.perform(patch("/moi/parametres-notification")
                .with(connecte(awa))
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
    }

    @Test
    void sansParticipantConnecteRetourne404() throws Exception {
        // jeton valide de participant, mais aucun compte avec cette adresse en base
        mockMvc.perform(get("/moi/notifications").with(ConnexionSimulee.participant("inconnu@exemple.com")))
                .andExpect(status().isNotFound());
    }

    @Test
    void sansUtilisateurConnecteRetourne401() throws Exception {
        mockMvc.perform(get("/moi/notifications"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    void unAdministrateurNAPasDEspaceParticipant() throws Exception {
        Utilisateur chef = utilisateur("chef", Role.ADMIN);

        mockMvc.perform(get("/moi/notifications").with(connecte(chef)))
                .andExpect(status().isForbidden());
    }

    /**
     * Simule la personne connectée comme le filtre JWT : son e-mail est le nom du
     * Principal, son rôle devient ROLE_ADMIN ou ROLE_PARTICIPANT.
     */
    private RequestPostProcessor connecte(Utilisateur utilisateur) {
        return ConnexionSimulee.connecte(utilisateur.getEmail(), utilisateur.getRole());
    }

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

    /** Enregistre une notification à une date précise, pour vérifier l'ordre. */
    private void notification(Utilisateur participant, Offre offre, LocalDateTime date) {
        Notification notification = new Notification(participant, offre, TypeNotification.NOUVELLE_OFFRE);
        notification.setDateEnvoi(date);
        notificationDepot.saveAndFlush(notification);
    }
}