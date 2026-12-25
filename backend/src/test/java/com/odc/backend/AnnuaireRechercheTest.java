package com.odc.backend;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;

/**
 * Recherche de l'annuaire construite selon les filtres demandés : mêmes
 * résultats, même tri et même total, avec ou sans comptage séparé.
 */
class AnnuaireRechercheTest extends BaseMessagerieTest {

    private Utilisateur moi;
    private Formation web;

    @BeforeEach
    void preparer() {
        moi = utilisateur("Moi", "Zzz", Role.PARTICIPANT, StatutCompte.ACTIF);
        web = formation("Développement web");
        Utilisateur awa = utilisateur("Awa", "Sawadogo", Role.PARTICIPANT, StatutCompte.ACTIF);
        Utilisateur ben = utilisateur("Ben", "Sanou", Role.PARTICIPANT, StatutCompte.ACTIF);
        utilisateur("Sali", "Kaboré", Role.PARTICIPANT, StatutCompte.ACTIF);
        utilisateur("Sam", "Sankara", Role.ADMIN, StatutCompte.ACTIF);
        utilisateur("Sita", "Savadogo", Role.PARTICIPANT, StatutCompte.SUSPENDU_INACTIF);
        formationValidee(awa, web);
        formationValidee(ben, web);
    }

    @Test
    void laRechercheParNomGardeLeTriParNomPuisPrenom() throws Exception {
        mockMvc.perform(get("/membres").param("nom", "SA").with(connecte(moi)))
                .andExpect(status().isOk())
                // nom ou prénom commençant par « sa », comptes actifs seulement, triés par nom
                .andExpect(jsonPath("$.content[*].nom", contains("Kaboré", "Sankara", "Sanou", "Sawadogo")))
                .andExpect(jsonPath("$.totalElements").value(4));
    }

    @Test
    void uneGrandePageCompteLeTotalSansPageSuivante() throws Exception {
        mockMvc.perform(get("/membres").param("nom", "sa").param("size", "10").with(connecte(moi)))
                .andExpect(jsonPath("$.content.length()").value(4))
                .andExpect(jsonPath("$.totalElements").value(4));
    }

    @Test
    void unePagePleineCompteLeTotalExact() throws Exception {
        mockMvc.perform(get("/membres").param("nom", "sa").param("size", "2").with(connecte(moi)))
                .andExpect(jsonPath("$.content[*].nom", contains("Kaboré", "Sankara")))
                .andExpect(jsonPath("$.totalElements").value(4));
        mockMvc.perform(get("/membres").param("nom", "sa").param("size", "2").param("page", "1")
                .with(connecte(moi)))
                .andExpect(jsonPath("$.content[*].nom", contains("Sanou", "Sawadogo")))
                .andExpect(jsonPath("$.totalElements").value(4));
    }

    @Test
    void lesFiltresSeCombinent() throws Exception {
        mockMvc.perform(get("/membres").param("nom", "sa").param("formation", web.getId().toString())
                .with(connecte(moi)))
                .andExpect(jsonPath("$.content[*].nom", contains("Sanou", "Sawadogo")))
                .andExpect(jsonPath("$.totalElements").value(2));
        mockMvc.perform(get("/membres").param("nom", "sa").param("role", "ADMIN").with(connecte(moi)))
                .andExpect(jsonPath("$.content[*].nom", contains("Sankara")))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void lesJokersDeLikeSontCherchesTelsQuels() throws Exception {
        mockMvc.perform(get("/membres").param("nom", "%").with(connecte(moi)))
                .andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(get("/membres").param("nom", "s_n").with(connecte(moi)))
                .andExpect(jsonPath("$.totalElements").value(0));
    }
}
