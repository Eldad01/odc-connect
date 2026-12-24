package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.FormationDepot;
import com.odc.backend.entite.Formation;

/**
 * @PreAuthorize de ControleurFormation et ControleurStatistiques. Les filtres
 * sont désactivés : seules les annotations des méthodes décident ici (les
 * règles par adresse sont testées dans SecuriteAccesTest).
 */
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Import(TestcontainersConfiguration.class)
@Transactional
class FormationsStatistiquesDroitsTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private FormationDepot formationDepot;

    @Test
    void unParticipantLitLesFormationsMaisNePeutPasLesModifier() throws Exception {
        Formation web = formationDepot.saveAndFlush(new Formation("Formation test droits"));
        long avant = formationDepot.count();

        mockMvc.perform(get("/formations").with(ConnexionSimulee.participant("awa@exemple.com")))
                .andExpect(status().isOk());

        mockMvc.perform(post("/formations")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"intitule\":\"Formation interdite\"}")
                .with(ConnexionSimulee.participant("awa@exemple.com")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
        mockMvc.perform(put("/formations/" + web.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"intitule\":\"Nouveau nom\"}")
                .with(ConnexionSimulee.participant("awa@exemple.com")))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/formations/" + web.getId())
                .with(ConnexionSimulee.participant("awa@exemple.com")))
                .andExpect(status().isForbidden());

        assertThat(formationDepot.count()).isEqualTo(avant);
        assertThat(formationDepot.findById(web.getId()).orElseThrow().getIntitule())
                .isEqualTo("Formation test droits");
    }

    @Test
    void unAdministrateurCreeUneFormation() throws Exception {
        mockMvc.perform(post("/formations")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"intitule\":\"Formation creee par l'admin\"}")
                .with(ConnexionSimulee.admin("admin@odc.bf")))
                .andExpect(status().isCreated());
    }

    @Test
    void lesStatistiquesSontReserveesALAdministrateur() throws Exception {
        mockMvc.perform(get("/statistiques").with(ConnexionSimulee.participant("awa@exemple.com")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        mockMvc.perform(get("/statistiques").with(ConnexionSimulee.admin("admin@odc.bf")))
                .andExpect(status().isOk());
    }

    @Test
    void sansUtilisateurConnecteFormationsEtStatistiquesRenvoient401() throws Exception {
        mockMvc.perform(get("/formations"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        mockMvc.perform(get("/statistiques"))
                .andExpect(status().isUnauthorized());
    }
}
