package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.jayway.jsonpath.JsonPath;
import com.odc.backend.entite.Utilisateur;

/** Checklist d'accueil et présence « En ligne maintenant » (lot 11). */
class AccueilTest extends BaseMessagerieTest {

    private void etat(Utilisateur moi, int terminees, String prochaine) throws Exception {
        mockMvc.perform(get("/accueil/checklist").with(connecte(moi))).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(4))
                .andExpect(jsonPath("$.nombreTerminees").value(terminees))
                .andExpect(prochaine == null ? jsonPath("$.prochaineEtape").doesNotExist()
                        : jsonPath("$.prochaineEtape.code").value(prochaine));
    }

    @Test
    void chaqueEtapeSeTermineParLActionAttendueEtLaProchaineEstLaPremiereRestante() throws Exception {
        Utilisateur awa = participant("Awa");
        mockMvc.perform(get("/accueil/checklist").with(connecte(awa))).andExpect(status().isOk())
                .andExpect(jsonPath("$.etapes[*].code").value(org.hamcrest.Matchers.contains("PROFIL", "PRESENTATION",
                        "CARTE", "EVENEMENT")))
                .andExpect(jsonPath("$.etapes[2].libelle").value("Explorer la carte des membres"))
                .andExpect(jsonPath("$.etapes[*].terminee").value(org.hamcrest.Matchers.everyItem(
                        org.hamcrest.Matchers.is(false))))
                .andExpect(jsonPath("$.prochaineEtape.libelle").value("Compléter mon profil"));

        // Profil : bio et ville ne suffisent pas, il faut aussi le pays.
        jdbc.update("UPDATE utilisateur SET bio = 'Développeuse', ville = 'Ouagadougou' WHERE id = ?", awa.getId());
        etat(awa, 0, "PROFIL");
        jdbc.update("UPDATE utilisateur SET pays = 'Burkina Faso' WHERE id = ?", awa.getId());
        etat(awa, 1, "PRESENTATION");

        // Carte : notée une seule fois ; l'étape suivante dans l'ordre reste PRESENTATION.
        mockMvc.perform(put("/accueil/carte-visitee").with(connecte(awa))).andExpect(status().isNoContent());
        LocalDateTime premiere = jdbc.queryForObject("SELECT carte_visitee_le FROM utilisateur WHERE id = ?",
                LocalDateTime.class, awa.getId());
        mockMvc.perform(put("/accueil/carte-visitee").with(connecte(awa))).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT carte_visitee_le FROM utilisateur WHERE id = ?", LocalDateTime.class,
                awa.getId())).isEqualTo(premiere);
        etat(awa, 2, "PRESENTATION");

        // Présentation : une publication, dans n'importe quelle catégorie.
        jdbc.update("INSERT INTO publication (auteur_id, categorie_id, texte) "
                + "VALUES (?, (SELECT min(id) FROM categorie_publication), 'Bonjour à tous')", awa.getId());
        etat(awa, 3, "EVENEMENT");

        // Événement : une inscription.
        Utilisateur chef = admin("Chef");
        Long evenement = jdbc.queryForObject("INSERT INTO evenement (titre, type, debut, fin, format, lien_visio, "
                + "organisateur_id) VALUES ('Atelier', 'ATELIER', ?, ?, 'EN_LIGNE', 'https://visio.exemple.com/x', ?) "
                + "RETURNING id", Long.class, LocalDateTime.now().plusDays(2), LocalDateTime.now().plusDays(2).plusHours(1),
                chef.getId());
        jdbc.update("INSERT INTO inscription_evenement (evenement_id, utilisateur_id) VALUES (?, ?)", evenement,
                awa.getId());
        etat(awa, 4, null);
    }

    @Test
    void laChecklistEstAussiDisponiblePourUnAdministrateur() throws Exception {
        etat(admin("Chef"), 0, "PROFIL");
        mockMvc.perform(get("/accueil/checklist")).andExpect(status().isUnauthorized());
        mockMvc.perform(put("/accueil/carte-visitee")).andExpect(status().isUnauthorized());
    }

    @Test
    void laPresenceCompteLesActifsEnLigneEtMontreCinqAvatarsDansUnOrdreStable() throws Exception {
        Utilisateur moi = participant("Moi");
        mockMvc.perform(get("/communaute/presence").with(connecte(moi))).andExpect(status().isOk());
        String avant = mockMvc.perform(get("/communaute/presence").with(connecte(moi))).andReturn().getResponse()
                .getContentAsString();

        LocalDateTime futur = LocalDateTime.now().plusMinutes(10); // plus récent que toute autre activité
        Utilisateur[] enLigne = new Utilisateur[6];
        String[] prenoms = { "Fanta", "Bakary", "Awa", "Ines", "Zoe", "Yann" };
        for (int i = 0; i < 6; i++) {
            enLigne[i] = participant(prenoms[i]);
        }
        // Bakary et Awa ont la même activité : départage par nom puis prénom, puis id.
        int[] minutes = { 6, 5, 5, 4, 3, 2 };
        for (int i = 0; i < 6; i++) {
            jdbc.update("UPDATE utilisateur SET derniere_activite = ? WHERE id = ?", futur.minusMinutes(10 - minutes[i]),
                    enLigne[i].getId());
        }
        Utilisateur absente = participant("Absente");
        jdbc.update("UPDATE utilisateur SET derniere_activite = ? WHERE id = ?", LocalDateTime.now().minusMinutes(3),
                absente.getId());
        Utilisateur suspendue = utilisateur("Suspendue", "Test", com.odc.backend.entite.Role.PARTICIPANT,
                com.odc.backend.entite.StatutCompte.SUSPENDU_INACTIF);
        jdbc.update("UPDATE utilisateur SET derniere_activite = ? WHERE id = ?", futur, suspendue.getId());
        jdbc.update("UPDATE utilisateur SET derniere_activite = ? WHERE id = ?", futur.plusMinutes(1), moi.getId());

        String apres = mockMvc.perform(get("/communaute/presence").with(connecte(moi))).andExpect(status().isOk())
                .andExpect(jsonPath("$.enLigne.length()").value(5))
                .andExpect(jsonPath("$.enLigne[0].email").doesNotExist())
                .andExpect(jsonPath("$.enLigne[0].derniereActivite").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        List<String> ordre = JsonPath.read(apres, "$.enLigne[*].prenom");
        assertThat(ordre).containsExactly("Fanta", "Awa", "Bakary", "Ines", "Zoe");
        assertThat(nombre(apres, "nombreEnLigne") - nombre(avant, "nombreEnLigne")).isEqualTo(6);
        assertThat(nombre(apres, "nombreActifs") - nombre(avant, "nombreActifs")).isEqualTo(7);
    }

    private static long nombre(String json, String champ) {
        return ((Number) JsonPath.read(json, "$." + champ)).longValue();
    }
}
