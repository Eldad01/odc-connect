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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.ParametresNotificationDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.ParametresNotification;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.TypeJeton;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.service.ServiceJeton;

import jakarta.persistence.EntityManager;

/** Endpoint POST /auth/activation (tâche 4, US 01, RG 03) avec PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class ActivationEndpointsTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UtilisateurDepot utilisateurDepot;
    @Autowired
    private ParametresNotificationDepot parametresNotificationDepot;
    @Autowired
    private ServiceJeton serviceJeton;
    @Autowired
    private PasswordEncoder encodeurMotDePasse;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private EntityManager entityManager;

    @Test
    void lActivationCreeLeMotDePasseEtLeCompteDevientActif() throws Exception {
        Utilisateur awa = invite();
        String lien = serviceJeton.creerJeton(awa, TypeJeton.ACTIVATION);

        mockMvc.perform(activation(lien, "MotDePasse2026"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Votre compte est activé. Vous pouvez maintenant vous connecter."));

        entityManager.flush();
        entityManager.clear();
        Utilisateur active = utilisateurDepot.findById(awa.getId()).orElseThrow();
        assertThat(active.getStatut()).isEqualTo(StatutCompte.ACTIF);
        assertThat(active.getMotDePasse()).startsWith("$2a$12$").doesNotContain("MotDePasse2026");
        assertThat(encodeurMotDePasse.matches("MotDePasse2026", active.getMotDePasse())).isTrue();
        ParametresNotification parametres = parametresNotificationDepot.findById(awa.getId()).orElseThrow();
        assertThat(parametres.isNotificationsActives()).isTrue();
        assertThat(parametres.isRappelsActifs()).isTrue();

        // Le compte peut maintenant se connecter
        mockMvc.perform(post("/auth/connexion").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"awa@exemple.com\",\"motDePasse\":\"MotDePasse2026\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void unLienDePlusDe72HeuresDonne410() throws Exception {
        Utilisateur awa = invite();
        String lien = serviceJeton.creerJeton(awa, TypeJeton.ACTIVATION);
        jdbc.update("update jeton set date_expiration = now() - interval '1 minute' where utilisateur_id = ?",
                awa.getId());
        entityManager.clear();

        mockMvc.perform(activation(lien, "MotDePasse2026"))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.code").value(410));
    }

    @Test
    void unLienDejaUtiliseDonne410() throws Exception {
        Utilisateur awa = invite();
        String lien = serviceJeton.creerJeton(awa, TypeJeton.ACTIVATION);
        mockMvc.perform(activation(lien, "MotDePasse2026"))
                .andExpect(status().isOk());

        mockMvc.perform(activation(lien, "AutreMotDePasse"))
                .andExpect(status().isGone());
    }

    @Test
    void unMotDePasseDeMoinsDe8CaracteresDonne400() throws Exception {
        Utilisateur awa = invite();
        String lien = serviceJeton.creerJeton(awa, TypeJeton.ACTIVATION);

        mockMvc.perform(activation(lien, "Court1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.champs[0].champ").value("motDePasse"))
                .andExpect(jsonPath("$.champs[0].message")
                        .value("Le mot de passe doit contenir entre 8 et 72 caractères."));

        assertThat(utilisateurDepot.findById(awa.getId()).orElseThrow().getStatut())
                .isEqualTo(StatutCompte.INVITATION_ENVOYEE);
    }

    @Test
    void unLienInventeDonne400() throws Exception {
        mockMvc.perform(activation("lien-invente", "MotDePasse2026"))
                .andExpect(status().isBadRequest());
    }

    private RequestBuilder activation(String jeton, String motDePasse) {
        return post("/auth/activation").contentType(MediaType.APPLICATION_JSON)
                .content("{\"jeton\":\"" + jeton + "\",\"motDePasse\":\"" + motDePasse + "\"}");
    }

    private Utilisateur invite() {
        return utilisateurDepot.saveAndFlush(new Utilisateur("Kaboré", "Awa", "awa@exemple.com",
                Role.PARTICIPANT, StatutCompte.INVITATION_ENVOYEE));
    }
}
