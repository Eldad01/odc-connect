package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

import com.jayway.jsonpath.JsonPath;
import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.service.EvenementCree;
import com.odc.backend.service.EvenementModifie;

/**
 * Lot 9, partie synchrone : préférences (GET et PATCH /notifications/preferences,
 * compatibles avec les anciennes routes), préférence « messages privés »,
 * filtre par catégorie et règle de EVENEMENT_MODIFIE.
 */
@RecordApplicationEvents
class NotificationsPreferencesTest extends BaseMessagerieTest {

    @Autowired
    private GroupeDepot groupeDepot;
    @Autowired
    private ApplicationEvents evenementsPublies;

    // --------------------------------------------------------------- préférences

    @Test
    void lesPreferencesOntDesValeursParDefautEtNeChangentQueCeQuiEstEnvoye() throws Exception {
        Utilisateur awa = participant("Awa");
        mockMvc.perform(get("/notifications/preferences").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.offres").value(true))
                .andExpect(jsonPath("$.rappelsOffres").value(true))
                .andExpect(jsonPath("$.commentaires").value(true))
                .andExpect(jsonPath("$.mentions").value(true))
                .andExpect(jsonPath("$.messagesPrives").value(true))
                .andExpect(jsonPath("$.evenements").value(true))
                .andExpect(jsonPath("$.publicationsGroupes").value(false))
                .andExpect(jsonPath("$.confirmationLecture").value(true));

        mockMvc.perform(patch("/notifications/preferences").with(connecte(awa)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"mentions\":false,\"offres\":false,\"confirmationLecture\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mentions").value(false))
                .andExpect(jsonPath("$.offres").value(false))
                .andExpect(jsonPath("$.commentaires").value(true))
                .andExpect(jsonPath("$.confirmationLecture").value(false));

        // Les anciennes routes voient les mêmes réglages, et inversement
        mockMvc.perform(get("/moi/parametres-notification").with(connecte(awa)))
                .andExpect(jsonPath("$.notificationsActives").value(false))
                .andExpect(jsonPath("$.rappelsActifs").value(true));
        mockMvc.perform(get("/messagerie/parametres").with(connecte(awa)))
                .andExpect(jsonPath("$.confirmationLecture").value(false));
        mockMvc.perform(patch("/moi/parametres-notification").with(connecte(awa))
                .contentType(MediaType.APPLICATION_JSON).content("{\"rappelsActifs\":false}"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/notifications/preferences").with(connecte(awa)))
                .andExpect(jsonPath("$.rappelsOffres").value(false))
                .andExpect(jsonPath("$.mentions").value(false));
    }

    @Test
    void unAdministrateurAAussiSesPreferences() throws Exception {
        Utilisateur admin = admin("Admin");
        mockMvc.perform(patch("/notifications/preferences").with(connecte(admin))
                .contentType(MediaType.APPLICATION_JSON).content("{\"publicationsGroupes\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publicationsGroupes").value(true))
                .andExpect(jsonPath("$.commentaires").value(true));
        mockMvc.perform(get("/notifications/preferences").with(connecte(admin)))
                .andExpect(jsonPath("$.publicationsGroupes").value(true));
        mockMvc.perform(get("/notifications/preferences")).andExpect(status().isUnauthorized());
    }

    @Test
    void sansLaPreferenceMessagesPrivesAucuneNotificationDeMessage() throws Exception {
        Utilisateur admin = admin("Admin");
        Utilisateur awa = participant("Awa");
        String json = mockMvc.perform(post("/messagerie/conversations/privees").with(connecte(admin))
                .contentType(MediaType.APPLICATION_JSON).content("{\"utilisateurId\":" + awa.getId() + "}"))
                .andReturn().getResponse().getContentAsString();
        Long conversation = ((Number) JsonPath.read(json, "$.id")).longValue();

        mockMvc.perform(patch("/notifications/preferences").with(connecte(awa)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"messagesPrives\":false}")).andExpect(status().isOk());
        ecrire(admin, conversation);
        assertThat(notificationsDeMessage(awa)).isZero();

        mockMvc.perform(patch("/notifications/preferences").with(connecte(awa)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"messagesPrives\":true}")).andExpect(status().isOk());
        ecrire(admin, conversation);
        assertThat(notificationsDeMessage(awa)).isEqualTo(1);
    }

    private void ecrire(Utilisateur qui, Long conversation) throws Exception {
        mockMvc.perform(post("/messagerie/conversations/{id}/messages", conversation).with(connecte(qui))
                .contentType(MediaType.APPLICATION_JSON).content("{\"contenu\":\"Bonjour\"}"))
                .andExpect(status().isCreated());
        synchroniser();
    }

    private long notificationsDeMessage(Utilisateur qui) {
        return jdbc.queryForObject("SELECT count(*) FROM notification WHERE participant_id = ? AND type = 'NOUVEAU_MESSAGE'",
                Long.class, qui.getId());
    }

    // ------------------------------------------------------- filtre par catégorie

    @Test
    void leFiltreParCategorieSeCombineAvecNonLues() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur moussa = participant("Moussa");
        Groupe groupe = groupeDepot.saveAndFlush(new Groupe(formation("Développement web NP"), "Promo NP", null,
                LocalDateTime.now()));
        jdbc.update("INSERT INTO membre_groupe (groupe_id, utilisateur_id, role, date_adhesion) VALUES (?, ?, 'MEMBRE', now())",
                groupe.getId(), awa.getId());
        Long categorie = jdbc.queryForObject("SELECT id FROM categorie_publication WHERE libelle = 'Entraide'", Long.class);
        String json = mockMvc.perform(post("/publications").with(connecte(awa)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"categorieId\":" + categorie + ",\"groupeId\":" + groupe.getId()
                        + ",\"texte\":\"Qui connaît Angular ?\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Long publication = ((Number) JsonPath.read(json, "$.id")).longValue();

        String insertion = "INSERT INTO notification (participant_id, type, date_envoi, lue, utilisateur_lie_id, "
                + "publication_id, titre) VALUES (?, ?, now(), ?, ?, ?, ?)";
        jdbc.update(insertion, awa.getId(), "COMMENTAIRE", false, moussa.getId(), publication, null);
        jdbc.update(insertion, awa.getId(), "MENTION", true, moussa.getId(), publication, null);
        jdbc.update(insertion, awa.getId(), "DEMANDE_CONTACT", false, moussa.getId(), null, null);
        jdbc.update(insertion, awa.getId(), "RAPPEL_EVENEMENT", false, null, null, "Atelier Angular");

        mockMvc.perform(get("/notifications").with(connecte(awa))).andExpect(jsonPath("$.totalElements").value(4));
        mockMvc.perform(get("/notifications").param("categorie", "COMMENTAIRES").with(connecte(awa)))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].type").value("COMMENTAIRE"))
                .andExpect(jsonPath("$.content[0].personne.prenom").value("Moussa"))
                .andExpect(jsonPath("$.content[0].personne.email").doesNotExist())
                .andExpect(jsonPath("$.content[0].publication.extrait").value("Qui connaît Angular ?"))
                .andExpect(jsonPath("$.content[0].groupe").doesNotExist());
        mockMvc.perform(get("/notifications").param("categorie", "MENTIONS").with(connecte(awa)))
                .andExpect(jsonPath("$.totalElements").value(1));
        mockMvc.perform(get("/notifications").param("categorie", "MENTIONS").param("nonLues", "true")
                .with(connecte(awa)))
                .andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(get("/notifications").param("categorie", "MESSAGES").with(connecte(awa)))
                .andExpect(jsonPath("$.content[0].type").value("DEMANDE_CONTACT"));
        mockMvc.perform(get("/notifications").param("categorie", "EVENEMENTS").with(connecte(awa)))
                .andExpect(jsonPath("$.content[0].evenement.titre").value("Atelier Angular"));
        mockMvc.perform(get("/notifications").param("categorie", "INCONNUE").with(connecte(awa)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/notifications/non-lues").with(connecte(awa))).andExpect(jsonPath("$.nombre").value(3));
        mockMvc.perform(post("/notifications/tout-lire").with(connecte(awa))).andExpect(jsonPath("$.nombre").value(3));
        mockMvc.perform(get("/notifications/non-lues").with(connecte(awa))).andExpect(jsonPath("$.nombre").value(0));
    }

    // ------------------------------------------------ événement modifié ou non

    @Test
    void seulsLaDateLHeureLeFormatLeLieuOuLeLienPrevientLesInscrits() throws Exception {
        Utilisateur admin = admin("Admin");
        LocalDateTime debut = LocalDateTime.now().plusDays(4).withNano(0);
        String json = mockMvc.perform(post("/evenements").with(connecte(admin)).contentType(MediaType.APPLICATION_JSON)
                .content(evenement("Atelier Angular", "Les signaux", "ODC Dakar", debut)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Long id = ((Number) JsonPath.read(json, "$.id")).longValue();
        assertThat(evenementsPublies.stream(EvenementCree.class)).containsExactly(new EvenementCree(id, admin.getId()));

        // Correction du titre, de la description et du déroulé : personne n'est prévenu
        mockMvc.perform(put("/evenements/{id}", id).with(connecte(admin)).contentType(MediaType.APPLICATION_JSON)
                .content(evenement("Atelier Angular 22", "Les signaux et les effets", "ODC Dakar", debut)
                        .replace("\"Accueil\"", "\"Accueil et café\"")))
                .andExpect(status().isOk());
        assertThat(evenementsPublies.stream(EvenementModifie.class)).isEmpty();

        // Nouveau lieu : les inscrits sont prévenus
        mockMvc.perform(put("/evenements/{id}", id).with(connecte(admin)).contentType(MediaType.APPLICATION_JSON)
                .content(evenement("Atelier Angular 22", "Les signaux et les effets", "ODC Ouaga", debut)))
                .andExpect(status().isOk());
        // Nouvelle heure : aussi
        mockMvc.perform(put("/evenements/{id}", id).with(connecte(admin)).contentType(MediaType.APPLICATION_JSON)
                .content(evenement("Atelier Angular 22", "Les signaux et les effets", "ODC Ouaga", debut.plusHours(1))))
                .andExpect(status().isOk());
        assertThat(evenementsPublies.stream(EvenementModifie.class))
                .containsExactly(new EvenementModifie(id, admin.getId()), new EvenementModifie(id, admin.getId()));
    }

    private static String evenement(String titre, String description, String lieu, LocalDateTime debut) {
        return """
                {"titre":"%s","description":"%s","type":"ATELIER","debut":"%s","fin":"%s","format":"PRESENTIEL",
                 "lieu":"%s","deroule":[{"heure":"14:00","titre":"Accueil"}]}
                """.formatted(titre, description, debut, debut.plusHours(2), lieu);
    }
}
