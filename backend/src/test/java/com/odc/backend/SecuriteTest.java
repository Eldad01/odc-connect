package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.securite.ServiceJetonAcces;

/**
 * Configuration de Spring Security (tâche 1) avec les vrais filtres et une
 * vraie base : 401 sans jeton, 403 sans le bon rôle, format commun des erreurs, CORS.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class SecuriteTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UtilisateurDepot utilisateurDepot;
    @Autowired
    private ServiceJetonAcces serviceJetonAcces;

    @Test
    void sansJetonLaReponseEst401AuFormatCommun() throws Exception {
        mockMvc.perform(get("/statistiques"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.message").value(
                        "Vous devez être connecté : jeton d'accès absent, invalide ou expiré."))
                .andExpect(jsonPath("$.date").exists());
    }

    @Test
    void unJetonInvalideDonne401() throws Exception {
        mockMvc.perform(get("/statistiques").header(HttpHeaders.AUTHORIZATION, "Bearer pas-un-jeton"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    void unParticipantSurLesStatistiquesRecoit403AuFormatCommun() throws Exception {
        String jeton = jeton("awa@exemple.com", Role.PARTICIPANT);

        mockMvc.perform(get("/statistiques").header(HttpHeaders.AUTHORIZATION, "Bearer " + jeton))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403))
                .andExpect(jsonPath("$.message").value(
                        "Accès refusé : vous n'avez pas le droit d'effectuer cette action."));
    }

    @Test
    void unAdministrateurAccedeAuxStatistiques() throws Exception {
        String jeton = jeton("admin@odc.bf", Role.ADMIN);

        mockMvc.perform(get("/statistiques").header(HttpHeaders.AUTHORIZATION, "Bearer " + jeton))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.offres").exists());
    }

    @Test
    void laDocumentationSwaggerEstPublique() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk());
    }

    @Test
    void unJetonPerimeEnvoyeSurUneAdressePubliqueNeBloquePasLaRequete() throws Exception {
        int code = mockMvc.perform(post("/auth/connexion").header(HttpHeaders.AUTHORIZATION, "Bearer perime"))
                .andReturn().getResponse().getStatus();

        assertThat(code).isNotIn(401, 403);
    }

    @Test
    void leFrontAngularPeutEnvoyerLeCookieDeRenouvellement() throws Exception {
        mockMvc.perform(options("/auth/renouvellement")
                .header(HttpHeaders.ORIGIN, "http://localhost:4200")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:4200"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true"));
    }

    @Test
    void uneOrigineInconnueEstRefuseeParCors() throws Exception {
        mockMvc.perform(options("/auth/renouvellement")
                .header(HttpHeaders.ORIGIN, "http://site-pirate.exemple")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andExpect(status().isForbidden());
    }

    private String jeton(String email, Role role) {
        Utilisateur utilisateur = utilisateurDepot.saveAndFlush(
                new Utilisateur("Kaboré", "Awa", email, role, StatutCompte.ACTIF));
        return serviceJetonAcces.creer(utilisateur);
    }
}
