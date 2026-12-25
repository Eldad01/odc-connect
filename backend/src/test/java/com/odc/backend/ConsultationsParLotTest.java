package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.jayway.jsonpath.JsonPath;
import com.odc.backend.depot.OffreDepot;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Offre;
import com.odc.backend.entite.TypeOffre;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.service.CompteurConsultations;

/**
 * GET /offres/{id} n'écrit plus en base : la consultation est comptée en
 * mémoire, écrite par lot, et les statistiques restent exactes.
 */
class ConsultationsParLotTest extends BaseMessagerieTest {

    @Autowired
    private OffreDepot offreDepot;
    @Autowired
    private CompteurConsultations compteurConsultations;

    @Test
    void laConsultationNEcritPlusEnBaseAChaqueAppel() throws Exception {
        Utilisateur awa = participant("Awa");
        Offre offre = offre(admin("Chef"));

        mockMvc.perform(get("/offres/{id}", offre.getId()).with(connecte(awa))).andExpect(status().isOk());
        mockMvc.perform(get("/offres/{id}", offre.getId()).with(connecte(awa))).andExpect(status().isOk());

        assertThat(consultationsEnBase(offre)).isZero();
        assertThat(compteurConsultations.enAttente(offre.getId())).isEqualTo(2);

        compteurConsultations.ecrire();

        assertThat(consultationsEnBase(offre)).isEqualTo(2);
        assertThat(compteurConsultations.enAttente(offre.getId())).isZero();
    }

    @Test
    void lesStatistiquesComptentLesConsultationsPasEncoreEcrites() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur chef = admin("Chef");
        Offre offre = offre(chef);
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(get("/offres/{id}", offre.getId()).with(connecte(awa))).andExpect(status().isOk());
        }

        String reponse = mockMvc.perform(get("/statistiques").with(connecte(chef)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        List<Integer> nombres = JsonPath.read(reponse,
                "$.consultations[?(@.offreId == " + offre.getId() + ")].nombreConsultations");
        assertThat(nombres).containsExactly(3);
    }

    private Offre offre(Utilisateur auteur) {
        Formation formation = formation("Développement web");
        Offre offre = new Offre("Stage Java", "Orange", TypeOffre.STAGE, "Description", "Java",
                "rh@exemple.com", auteur);
        offre.getFormations().add(formation);
        return offreDepot.saveAndFlush(offre);
    }

    private int consultationsEnBase(Offre offre) {
        return jdbc.queryForObject("SELECT nombre_consultations FROM offre WHERE id = ?", Integer.class,
                offre.getId());
    }
}
