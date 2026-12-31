package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import com.jayway.jsonpath.JsonPath;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.service.ServiceConversations;

/**
 * Lot 13 : conversations de groupe désactivées (app.messagerie.groupes-actives
 * faux, la valeur par défaut). Un groupe déjà en base reste en base, mais
 * n'apparaît nulle part et ne s'ouvre pas (404). La messagerie privée ne
 * change pas. L'ancien comportement est testé par MessagerieTest et
 * GroupesEtNonLusTest, avec {@link AncienComportement}.
 */
class MessagerieGroupesDesactivesTest extends BaseMessagerieTest {

    @Autowired
    private ServiceConversations serviceConversations;

    @Test
    void leReglageEstFauxParDefaut() {
        assertThat(serviceConversations.groupesActives()).isFalse();
    }

    @Test
    void aucunGroupeNestCreeAuDemarrageNiALaCreationDUneFormation() throws Exception {
        formationDepot.saveAndFlush(new Formation("Sans groupe"));

        serviceConversations.creerGroupesManquants(); // comme au démarrage
        mockMvc.perform(post("/formations").with(connecte(admin("Chef")))
                .contentType(MediaType.APPLICATION_JSON).content("{\"intitule\":\"Nouvelle formation\"}"))
                .andExpect(status().isCreated());
        synchroniser();

        assertThat(groupesEnBase()).isZero();
    }

    @Test
    void unGroupeExistantNApparaitNullePartEtLaMessageriePriveeMarche() throws Exception {
        Formation java = formation("Java"); // crée aussi le groupe en base, comme avant le lot 13
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        formationValidee(awa, java);
        formationValidee(ben, java);
        long groupe = groupeDe(java);
        messageEnBase(groupe, ben, "Message de groupe");
        long privee = ouvrirPrivee(awa, ben);
        envoyer(ben, privee, "Bonjour Awa").andExpect(status().isCreated());

        mockMvc.perform(get("/messagerie/conversations").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(privee))
                .andExpect(jsonPath("$.content[0].type").value("PRIVEE"));
        mockMvc.perform(get("/messagerie/non-lus").with(connecte(awa)))
                .andExpect(jsonPath("$.nombre").value(1)); // seulement le message privé
        mockMvc.perform(get("/messagerie/etat").with(connecte(awa)))
                .andExpect(jsonPath("$.messagesNonLus").value(1));
        mockMvc.perform(get("/messagerie/conversations/{id}/messages", privee).with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].contenu").value("Bonjour Awa"));

        mockMvc.perform(post("/messagerie/tout-lire").with(connecte(awa))).andExpect(status().isOk());
        synchroniser();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lecture_conversation WHERE conversation_id = ?",
                Integer.class, groupe)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lecture_conversation WHERE conversation_id = ?"
                + " AND utilisateur_id = ?", Integer.class, privee, awa.getId())).isEqualTo(1);
        // Aucune donnée supprimée
        assertThat(groupesEnBase()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM message WHERE conversation_id = ?",
                Integer.class, groupe)).isEqualTo(1);
    }

    @Test
    void lesRoutesDUnGroupeRepondent404PourUnMembreCommePourLAdministrateur() throws Exception {
        Formation java = formation("Java");
        Utilisateur awa = participant("Awa");
        formationValidee(awa, java);
        Utilisateur chef = admin("Chef");
        long groupe = groupeDe(java);
        long message = messageEnBase(groupe, awa, "Règlement du groupe");

        for (Utilisateur moi : new Utilisateur[] { awa, chef }) {
            mockMvc.perform(get("/messagerie/conversations/{id}/messages", groupe).with(connecte(moi)))
                    .andExpect(status().isNotFound());
            mockMvc.perform(get("/messagerie/conversations/{id}/messages", groupe).param("apres", "0")
                    .with(connecte(moi))).andExpect(status().isNotFound());
            envoyer(moi, groupe, "Bonjour").andExpect(status().isNotFound());
            mockMvc.perform(post("/messagerie/conversations/{id}/lecture", groupe).with(connecte(moi))
                    .contentType(MediaType.APPLICATION_JSON).content("{\"dernierMessageId\":" + message + "}"))
                    .andExpect(status().isNotFound());
            mockMvc.perform(get("/messagerie/conversations/{id}/epingles", groupe).with(connecte(moi)))
                    .andExpect(status().isNotFound());
        }
        mockMvc.perform(patch("/messagerie/messages/{id}/epingle", message).with(connecte(chef))
                .contentType(MediaType.APPLICATION_JSON).content("{\"epingle\":true}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/messagerie/messages/{id}", message).with(connecte(chef)))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/signalements").with(connecte(awa)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"messageId\":" + message + ",\"motif\":\"Propos déplacés\"}"))
                .andExpect(status().isNotFound());
        synchroniser();
        assertThat(jdbc.queryForObject("SELECT epingle FROM message WHERE id = ?", Boolean.class, message)).isFalse();
        assertThat(jdbc.queryForObject("SELECT supprime_le IS NULL FROM message WHERE id = ?", Boolean.class,
                message)).isTrue();
    }

    @Test
    void lEpinglageRepond404MemeSurUneConversationPrivee() throws Exception {
        Formation java = formation("Java");
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        formationValidee(awa, java);
        formationValidee(ben, java);
        long privee = ouvrirPrivee(awa, ben);
        long message = messageEnBase(privee, ben, "Bonjour");

        mockMvc.perform(get("/messagerie/conversations/{id}/epingles", privee).with(connecte(awa)))
                .andExpect(status().isNotFound());
        mockMvc.perform(patch("/messagerie/messages/{id}/epingle", message).with(connecte(admin("Chef")))
                .contentType(MediaType.APPLICATION_JSON).content("{\"epingle\":true}"))
                .andExpect(status().isNotFound());
    }

    // ---------- Outils ----------

    private int groupesEnBase() {
        return jdbc.queryForObject("SELECT count(*) FROM conversation WHERE type = 'GROUPE'", Integer.class);
    }

    private long groupeDe(Formation formation) {
        return jdbc.queryForObject("SELECT id FROM conversation WHERE type = 'GROUPE' AND formation_id = ?",
                Long.class, formation.getId());
    }

    private long messageEnBase(long conversationId, Utilisateur expediteur, String contenu) {
        return jdbc.queryForObject("INSERT INTO message (conversation_id, expediteur_id, contenu)"
                + " VALUES (?, ?, ?) RETURNING id", Long.class, conversationId, expediteur.getId(), contenu);
    }

    private long ouvrirPrivee(Utilisateur moi, Utilisateur autre) throws Exception {
        String reponse = mockMvc.perform(post("/messagerie/conversations/privees").with(connecte(moi))
                .contentType(MediaType.APPLICATION_JSON).content("{\"utilisateurId\":" + autre.getId() + "}"))
                .andExpect(status().is2xxSuccessful())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(reponse, "$.id")).longValue();
    }

    private org.springframework.test.web.servlet.ResultActions envoyer(Utilisateur moi, long conversationId,
            String contenu) throws Exception {
        return mockMvc.perform(post("/messagerie/conversations/{id}/messages", conversationId).with(connecte(moi))
                .contentType(MediaType.APPLICATION_JSON).content("{\"contenu\":\"" + contenu + "\"}"));
    }
}
