package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import com.jayway.jsonpath.JsonPath;
import com.odc.backend.entite.Conversation;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.service.ServiceConversations;

/**
 * Performances de la messagerie : groupes créés une seule fois (au démarrage
 * et à la création d'une formation) et non lus plafonnés à 100 par conversation.
 */
@AncienComportement // lot 13 : groupes de messagerie et e-mails d'offres activés
class GroupesEtNonLusTest extends BaseMessagerieTest {

    @Autowired
    private ServiceConversations serviceConversations;

    @Test
    void lesNonLusSontPlafonnesACentParConversation() throws Exception {
        Formation formation = formation("Data science");
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        formationValidee(awa, formation);
        formationValidee(ben, formation);
        long privee = conversationDepot.save(Conversation.privee(awa, ben)).getId();
        synchroniser();
        jdbc.update("INSERT INTO message (conversation_id, expediteur_id, contenu)"
                + " SELECT ?, ?, 'Bonjour' FROM generate_series(1, 105)", privee, ben.getId());

        String reponse = mockMvc.perform(get("/messagerie/conversations").with(connecte(awa)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        Integer nonLus = JsonPath.<java.util.List<Integer>>read(reponse,
                "$.content[?(@.id == " + privee + ")].nonLus").get(0);
        assertThat(nonLus).isEqualTo(100);

        mockMvc.perform(get("/messagerie/non-lus").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value(100));
        // L'expéditeur n'a aucun non lu : ses propres messages ne comptent pas.
        mockMvc.perform(get("/messagerie/non-lus").with(connecte(ben)))
                .andExpect(jsonPath("$.nombre").value(0));
    }

    @Test
    void sousLePlafondLeNombreExactEstRenvoye() throws Exception {
        Formation formation = formation("Cloud");
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        formationValidee(awa, formation);
        formationValidee(ben, formation);
        long privee = conversationDepot.save(Conversation.privee(awa, ben)).getId();
        synchroniser();
        jdbc.update("INSERT INTO message (conversation_id, expediteur_id, contenu)"
                + " SELECT ?, ?, 'Salut' FROM generate_series(1, 37)", privee, ben.getId());

        mockMvc.perform(get("/messagerie/non-lus").with(connecte(awa)))
                .andExpect(jsonPath("$.nombre").value(37));
    }

    @Test
    void laCreationDUneFormationCreeSonGroupe() throws Exception {
        Utilisateur chef = admin("Chef");

        String reponse = mockMvc.perform(post("/formations").with(connecte(chef))
                .contentType(MediaType.APPLICATION_JSON).content("{\"intitule\":\"Robotique\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long formationId = ((Number) JsonPath.read(reponse, "$.id")).longValue();

        assertThat(nombreDeGroupes(formationId)).isEqualTo(1);
    }

    @Test
    void auDemarrageLesGroupesManquantsSontCreesUneSeuleFois() {
        long sansGroupe = formationDepot.saveAndFlush(new Formation("Formation importée")).getId();
        assertThat(nombreDeGroupes(sansGroupe)).isZero();

        serviceConversations.creerGroupesManquants();
        serviceConversations.creerGroupesManquants();

        assertThat(nombreDeGroupes(sansGroupe)).isEqualTo(1);
    }

    @Test
    void creerDeuxFoisLeGroupeDUneFormationNeFaitPasDeDoublon() {
        Formation formation = formation("Électronique");

        conversationDepot.creerGroupe(formation.getId());

        assertThat(nombreDeGroupes(formation.getId())).isEqualTo(1);
    }

    private long nombreDeGroupes(long formationId) {
        return jdbc.queryForObject("SELECT count(*) FROM conversation WHERE type = 'GROUPE' AND formation_id = ?",
                Long.class, formationId);
    }
}
