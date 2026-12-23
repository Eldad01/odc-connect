package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;

/**
 * Premier administrateur créé au vrai démarrage de l'API (PostgreSQL), à partir
 * des propriétés app.admin.* : il est actif et peut se connecter tout de suite.
 */
@SpringBootTest(properties = {
        "app.admin.email=Premier.Admin@odc.bf",
        "app.admin.prenom=Fatou",
        "app.admin.nom=Sawadogo",
        "app.admin.mot-de-passe=SecretAdmin2026" })
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class PremierAdministrateurTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UtilisateurDepot utilisateurDepot;

    @Test
    void lAdministrateurEstCreeAuDemarrageEtPeutSeConnecter() throws Exception {
        Utilisateur admin = utilisateurDepot.findByEmailIgnoreCase("premier.admin@odc.bf").orElseThrow();
        assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
        assertThat(admin.getStatut()).isEqualTo(StatutCompte.ACTIF);
        assertThat(admin.getMotDePasse()).startsWith("$2a$12$").doesNotContain("SecretAdmin2026");

        mockMvc.perform(post("/auth/connexion").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"premier.admin@odc.bf\",\"motDePasse\":\"SecretAdmin2026\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"));
    }
}
