package com.odc.backend;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;


import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.OffreDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Offre;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;

/** Endpoints /moi/favoris (US 08, RG 11), avec PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Import(TestcontainersConfiguration.class)
@Transactional
class FavorisEndpointsTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UtilisateurDepot utilisateurDepot;
    @Autowired
    private OffreDepot offreDepot;

    @Test
    void ajouteUnFavoriPuisLeRetrouveDansSaListe() throws Exception {
        Utilisateur awa = utilisateur("awa", Role.PARTICIPANT);
        Offre offre = offre("Stage Java");

        mockMvc.perform(post("/moi/favoris/" + offre.getId()).with(connecte(awa)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/moi/favoris/" + offre.getId()))
                .andExpect(jsonPath("$.offreId").value(offre.getId()))
                .andExpect(jsonPath("$.titre").value("Stage Java"));

        mockMvc.perform(get("/moi/favoris").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].titre").value("Stage Java"));
    }

    @Test
    void refuseUnFavoriEnDoubleAvec409() throws Exception {
        Utilisateur awa = utilisateur("awa", Role.PARTICIPANT);
        Offre offre = offre("Stage Java");
        mockMvc.perform(post("/moi/favoris/" + offre.getId()).with(connecte(awa)))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/moi/favoris/" + offre.getId()).with(connecte(awa)))
                .andExpect(status().isConflict());
    }

    @Test
    void offreInconnueRetourne404() throws Exception {
        Utilisateur awa = utilisateur("awa", Role.PARTICIPANT);

        mockMvc.perform(post("/moi/favoris/999999").with(connecte(awa)))
                .andExpect(status().isNotFound());
    }

    @Test
    void identifiantDOffreInvalideRetourne400() throws Exception {
        Utilisateur awa = utilisateur("awa", Role.PARTICIPANT);

        mockMvc.perform(post("/moi/favoris/abc").with(connecte(awa)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void retireUnFavoriAvec204() throws Exception {
        Utilisateur awa = utilisateur("awa", Role.PARTICIPANT);
        Offre offre = offre("Stage Java");
        mockMvc.perform(post("/moi/favoris/" + offre.getId()).with(connecte(awa)))
                .andExpect(status().isCreated());

        mockMvc.perform(delete("/moi/favoris/" + offre.getId()).with(connecte(awa)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/moi/favoris").with(connecte(awa)))
                .andExpect(jsonPath("$.content.length()").value(0));
    }

    @Test
    void lesFavorisSontVisiblesParLeurProprietaireSeulement() throws Exception {
        Utilisateur awa = utilisateur("awa", Role.PARTICIPANT);
        Utilisateur ben = utilisateur("ben", Role.PARTICIPANT);
        Offre offre = offre("Stage Java");
        mockMvc.perform(post("/moi/favoris/" + offre.getId()).with(connecte(awa)))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/moi/favoris").with(connecte(ben)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0));
    }

    @Test
    void unAdministrateurNAPasDeFavoris() throws Exception {
        Utilisateur chef = utilisateur("chef", Role.ADMIN);

        mockMvc.perform(get("/moi/favoris").with(connecte(chef)))
                .andExpect(status().isForbidden());
    }

    private RequestPostProcessor connecte(Utilisateur utilisateur) {
        return ConnexionSimulee.connecte(utilisateur.getEmail(), utilisateur.getRole());
    }

    private Utilisateur utilisateur(String prenom, Role role) {
        return utilisateurDepot.save(new Utilisateur("Test", prenom, prenom + "@exemple.com", role,
                StatutCompte.ACTIF));
    }

    private Offre offre(String titre) {
        Utilisateur admin = utilisateurDepot.findByEmailIgnoreCase("admin@exemple.com")
                .orElseGet(() -> utilisateur("admin", Role.ADMIN));
        return offreDepot.saveAndFlush(new Offre(titre, "Orange", "STAGE", "Description", "Java", "rh@exemple.com",
                admin));
    }
}