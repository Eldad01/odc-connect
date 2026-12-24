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
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.odc.backend.depot.ConversationDepot;
import com.odc.backend.depot.MessageDepot;
import com.odc.backend.depot.SignalementDepot;
import com.odc.backend.entite.Conversation;
import com.odc.backend.entite.Message;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.Signalement;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;

/** Signalements : POST /signalements (tout connecté), GET et PATCH (ADMIN). */
class SignalementsTest extends BaseMessagerieTest {

    @Autowired
    private ConversationDepot conversationDepot;
    @Autowired
    private MessageDepot messageDepot;
    @Autowired
    private SignalementDepot signalementDepot;

    @Test
    void signaleUnMessageQuIlVoit() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur chef = admin("Chef");
        Message message = message(chef, awa, "Message gênant");

        signaler(awa, "{\"messageId\":" + message.getId() + ",\"motif\":\"  Propos déplacés  \"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.cible").value("MESSAGE"))
                .andExpect(jsonPath("$.statut").value("OUVERT"))
                .andExpect(jsonPath("$.motif").value("Propos déplacés"))
                .andExpect(jsonPath("$.extraitMessage").value("Message gênant"))
                .andExpect(jsonPath("$.auteurMessage.id").value(chef.getId()))
                .andExpect(jsonPath("$.auteur.id").value(awa.getId()));
    }

    @Test
    void signaleUnMembre() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");

        signaler(awa, "{\"membreId\":" + ben.getId() + ",\"motif\":\"Faux profil\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.cible").value("MEMBRE"))
                .andExpect(jsonPath("$.membre.id").value(ben.getId()))
                .andExpect(jsonPath("$.messageId").doesNotExist());
    }

    @Test
    void exactementUneCibleEtUnMotifValide() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        Message message = message(ben, awa, "Bonjour");

        signaler(awa, "{\"motif\":\"Rien\"}").andExpect(status().isBadRequest());
        signaler(awa, "{\"messageId\":" + message.getId() + ",\"membreId\":" + ben.getId() + ",\"motif\":\"Deux\"}")
                .andExpect(status().isBadRequest());
        signaler(awa, "{\"membreId\":" + ben.getId() + ",\"motif\":\"   \"}").andExpect(status().isBadRequest());
        signaler(awa, "{\"membreId\":" + ben.getId() + ",\"motif\":\"" + "m".repeat(501) + "\"}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void onNeSeSignalePasSoiMeme() throws Exception {
        Utilisateur awa = participant("Awa");
        Message sien = message(awa, admin("Chef"), "Mon message");

        signaler(awa, "{\"membreId\":" + awa.getId() + ",\"motif\":\"Moi\"}").andExpect(status().isBadRequest());
        signaler(awa, "{\"messageId\":" + sien.getId() + ",\"motif\":\"Moi\"}").andExpect(status().isBadRequest());
    }

    @Test
    void unMessageInvisibleOuUneCibleInconnueDonne404() throws Exception {
        Utilisateur awa = participant("Awa");
        Message ailleurs = message(participant("Ben"), admin("Chef"), "Conversation privée");
        Utilisateur invite = utilisateur("Paul", "Invite", Role.PARTICIPANT, StatutCompte.INVITATION_ENVOYEE);

        signaler(awa, "{\"messageId\":" + ailleurs.getId() + ",\"motif\":\"Curieux\"}").andExpect(status().isNotFound());
        signaler(awa, "{\"messageId\":999999,\"motif\":\"Inconnu\"}").andExpect(status().isNotFound());
        signaler(awa, "{\"membreId\":999999,\"motif\":\"Inconnu\"}").andExpect(status().isNotFound());
        signaler(awa, "{\"membreId\":" + invite.getId() + ",\"motif\":\"Inactif\"}").andExpect(status().isNotFound());
    }

    @Test
    void unSeulSignalementOuvertParAuteurEtParCible() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        Utilisateur chef = admin("Chef");
        Message message = message(chef, awa, "Bonjour");

        signaler(awa, "{\"membreId\":" + ben.getId() + ",\"motif\":\"Un\"}").andExpect(status().isCreated());
        signaler(awa, "{\"membreId\":" + ben.getId() + ",\"motif\":\"Deux\"}").andExpect(status().isConflict());
        signaler(participant("Kadi"), "{\"membreId\":" + ben.getId() + ",\"motif\":\"Autre auteur\"}")
                .andExpect(status().isCreated());
        long id = signalementDepot.findAll().stream()
                .filter(s -> s.getAuteur().getId().equals(awa.getId())).findFirst().orElseThrow().getId();
        signaler(awa, "{\"messageId\":" + message.getId() + ",\"motif\":\"Un\"}").andExpect(status().isCreated());
        signaler(awa, "{\"messageId\":" + message.getId() + ",\"motif\":\"Deux\"}").andExpect(status().isConflict());

        traiter(chef, id, "{}").andExpect(status().isOk());
        signaler(awa, "{\"membreId\":" + ben.getId() + ",\"motif\":\"Encore\"}").andExpect(status().isCreated());
    }

    @Test
    void lAdministrateurListeLesOuvertsLesPlusAnciensDAbord() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        Utilisateur chef = admin("Chef");
        Signalement recent = signalement(awa, ben, 1);
        Signalement ancien = signalement(participant("Kadi"), ben, 5);
        Signalement traite = signalement(participant("Rose"), ben, 10);
        traite.traiter(chef, LocalDateTime.now());

        String json = mockMvc.perform(get("/signalements").with(connecte(chef)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[0].id").value(ancien.getId()))
                .andExpect(jsonPath("$.content[1].id").value(recent.getId()))
                .andExpect(jsonPath("$.content[2].id").value(traite.getId()))
                .andReturn().getResponse().getContentAsString();
        assertThat(json).doesNotContain("@exemple.com");
        mockMvc.perform(get("/signalements").param("statut", "OUVERT").with(connecte(chef)))
                .andExpect(jsonPath("$.totalElements").value(2));
        mockMvc.perform(get("/signalements").param("statut", "TRAITE").with(connecte(chef)))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].traitePar.id").value(chef.getId()));
    }

    @Test
    void traiterEtSupprimerLeMessageSignale() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur chef = admin("Chef");
        Utilisateur moderateur = admin("Moderateur");
        Message message = message(chef, awa, "Contenu signalé");
        long id = idSignalement(signaler(awa, "{\"messageId\":" + message.getId() + ",\"motif\":\"Spam\"}"));

        traiter(moderateur, id, "{\"supprimerMessage\":true}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("TRAITE"))
                .andExpect(jsonPath("$.traitePar.id").value(moderateur.getId()))
                .andExpect(jsonPath("$.dateTraitement").exists())
                .andExpect(jsonPath("$.extraitMessage").value("Ce message a été supprimé"));
        entityManager.flush();
        assertThat(jdbc.queryForObject("SELECT supprime_par_id FROM message WHERE id = ?", Long.class,
                message.getId())).isEqualTo(moderateur.getId());

        traiter(moderateur, id, "{}").andExpect(status().isConflict());
    }

    @Test
    void traiterSansSupprimerLeMessage() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur chef = admin("Chef");
        Message message = message(chef, awa, "Contenu correct");
        long id = idSignalement(signaler(awa, "{\"messageId\":" + message.getId() + ",\"motif\":\"Erreur\"}"));

        mockMvc.perform(patch("/signalements/{id}", id).with(connecte(chef)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("TRAITE"))
                .andExpect(jsonPath("$.extraitMessage").value("Contenu correct"));
    }

    @Test
    void pasDeMessageASupprimerPourUnMembreEtSignalementInconnu() throws Exception {
        Utilisateur chef = admin("Chef");
        Signalement surMembre = signalement(participant("Awa"), participant("Ben"), 1);

        traiter(chef, surMembre.getId(), "{\"supprimerMessage\":true}").andExpect(status().isBadRequest());
        traiter(chef, 999999L, "{}").andExpect(status().isNotFound());
    }

    @Test
    void unParticipantNeListeNiNeTraite() throws Exception {
        Utilisateur awa = participant("Awa");
        Signalement signalement = signalement(awa, participant("Ben"), 1);

        mockMvc.perform(get("/signalements").with(connecte(awa)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(403));
        traiter(awa, signalement.getId(), "{}").andExpect(status().isForbidden());
        // jeton ADMIN pour un compte participant : refusé aussi
        mockMvc.perform(get("/signalements").with(connecteAvecLeRole(awa, Role.ADMIN)))
                .andExpect(status().isForbidden());
    }

    @Test
    void sansJetonRetourne401() throws Exception {
        mockMvc.perform(post("/signalements").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/signalements")).andExpect(status().isUnauthorized());
    }

    private ResultActions signaler(Utilisateur auteur, String corps) throws Exception {
        return mockMvc.perform(post("/signalements").with(connecte(auteur))
                .contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    private ResultActions traiter(Utilisateur admin, long id, String corps) throws Exception {
        return mockMvc.perform(patch("/signalements/{id}", id).with(connecte(admin))
                .contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    /** Message de « expediteur » dans une conversation privée avec « autre ». */
    private Message message(Utilisateur expediteur, Utilisateur autre, String contenu) {
        Conversation conversation = conversationDepot.save(Conversation.privee(expediteur, autre));
        return messageDepot.save(new Message(conversation, expediteur, contenu));
    }

    /** Signalement d'un membre créé il y a « heures » heures. */
    private Signalement signalement(Utilisateur auteur, Utilisateur membre, int heures) {
        return signalementDepot.save(new Signalement(auteur, null, membre, "Motif",
                LocalDateTime.now().minusHours(heures)));
    }

    private long idSignalement(ResultActions resultat) throws Exception {
        Number id = com.jayway.jsonpath.JsonPath.read(
                resultat.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        return id.longValue();
    }
}
