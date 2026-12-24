package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;

import jakarta.servlet.http.Cookie;

/**
 * Endpoints /auth/connexion, /auth/renouvellement et /auth/deconnexion (tâche 3)
 * avec les vrais filtres de sécurité et PostgreSQL.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class AuthentificationEndpointsTest {

    private static final String COOKIE = "jeton_renouvellement";
    private static final String MOT_DE_PASSE = "MotDePasse2026";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UtilisateurDepot utilisateurDepot;
    @Autowired
    private PasswordEncoder encodeurMotDePasse;

    // ---------- Connexion ----------

    @Test
    void unCompteActifSeConnecteEtUtiliseSonJetonDAcces() throws Exception {
        compte("awa@exemple.com", Role.PARTICIPANT, StatutCompte.ACTIF);

        MvcResult resultat = mockMvc.perform(connexion("awa@exemple.com", MOT_DE_PASSE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.typeJeton").value("Bearer"))
                .andExpect(jsonPath("$.expireDans").value(900))
                .andExpect(jsonPath("$.role").value("PARTICIPANT"))
                .andExpect(jsonPath("$.prenom").value("Awa"))
                .andExpect(cookie().exists(COOKIE))
                .andExpect(cookie().httpOnly(COOKIE, true))
                .andExpect(cookie().secure(COOKIE, true))
                .andExpect(cookie().sameSite(COOKIE, "Strict"))
                .andExpect(cookie().path(COOKIE, "/"))
                .andExpect(cookie().maxAge(COOKIE, 7 * 24 * 3600))
                .andReturn();

        String jetonAcces = JsonPath.read(
                resultat.getResponse().getContentAsString(), "$.jetonAcces");
        mockMvc.perform(get("/formations").header(HttpHeaders.AUTHORIZATION, "Bearer " + jetonAcces))
                .andExpect(status().isOk());
    }

    @Test
    void unMauvaisMotDePasseDonne401AvecLeMemeMessageQuUneAdresseInconnue() throws Exception {
        compte("awa@exemple.com", Role.PARTICIPANT, StatutCompte.ACTIF);

        mockMvc.perform(connexion("awa@exemple.com", "MauvaisMotDePasse"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Adresse e-mail ou mot de passe incorrect."))
                .andExpect(cookie().doesNotExist(COOKIE));
        mockMvc.perform(connexion("inconnu@exemple.com", MOT_DE_PASSE))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Adresse e-mail ou mot de passe incorrect."));
    }

    @Test
    void unCompteNonActifNePeutPasSeConnecter() throws Exception {
        compte("suspendu@exemple.com", Role.PARTICIPANT, StatutCompte.SUSPENDU_INACTIF);
        Utilisateur invite = utilisateurDepot.saveAndFlush(new Utilisateur("Ouédraogo", "Ali",
                "invite@exemple.com", Role.PARTICIPANT, StatutCompte.INVITATION_ENVOYEE));

        mockMvc.perform(connexion("suspendu@exemple.com", MOT_DE_PASSE))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Votre compte n'est pas actif. Contactez un administrateur."))
                .andExpect(cookie().doesNotExist(COOKIE));
        mockMvc.perform(connexion(invite.getEmail(), MOT_DE_PASSE))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void desChampsVidesDonnent400() throws Exception {
        mockMvc.perform(post("/auth/connexion").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"\",\"motDePasse\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.champs.length()").value(2));
    }

    // ---------- Renouvellement ----------

    @Test
    void leRenouvellementDonneUnNouveauJetonEtRemplaceLeCookie() throws Exception {
        compte("awa@exemple.com", Role.PARTICIPANT, StatutCompte.ACTIF);
        Cookie premier = mockMvc.perform(connexion("awa@exemple.com", MOT_DE_PASSE))
                .andReturn().getResponse().getCookie(COOKIE);

        Cookie second = mockMvc.perform(post("/auth/renouvellement").cookie(premier))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jetonAcces").isNotEmpty())
                .andExpect(cookie().httpOnly(COOKIE, true))
                .andReturn().getResponse().getCookie(COOKIE);

        assertThat(second.getValue()).isNotEqualTo(premier.getValue());
        // L'ancien jeton a servi une fois : il est refusé
        mockMvc.perform(post("/auth/renouvellement").cookie(premier))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Votre session a expiré : reconnectez-vous."));
        mockMvc.perform(post("/auth/renouvellement").cookie(second))
                .andExpect(status().isOk());
    }

    @Test
    void sansCookieLeRenouvellementDonne401() throws Exception {
        mockMvc.perform(post("/auth/renouvellement"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/auth/renouvellement").cookie(new Cookie(COOKIE, "invente")))
                .andExpect(status().isUnauthorized());
    }

    // ---------- Déconnexion ----------

    @Test
    void laDeconnexionEffaceLeCookieEtInvalideLeJetonDeRenouvellement() throws Exception {
        compte("awa@exemple.com", Role.PARTICIPANT, StatutCompte.ACTIF);
        MvcResult connexion = mockMvc.perform(connexion("awa@exemple.com", MOT_DE_PASSE)).andReturn();
        Cookie cookie = connexion.getResponse().getCookie(COOKIE);
        String jetonAcces = JsonPath.read(
                connexion.getResponse().getContentAsString(), "$.jetonAcces");

        mockMvc.perform(post("/auth/deconnexion").header(HttpHeaders.AUTHORIZATION, "Bearer " + jetonAcces))
                .andExpect(status().isNoContent())
                .andExpect(cookie().maxAge(COOKIE, 0))
                .andExpect(cookie().value(COOKIE, ""));

        mockMvc.perform(post("/auth/renouvellement").cookie(cookie))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void laDeconnexionDemandeDEtreConnecte() throws Exception {
        mockMvc.perform(post("/auth/deconnexion"))
                .andExpect(status().isUnauthorized());
    }

    private RequestBuilder connexion(String email, String motDePasse) {
        return post("/auth/connexion").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"motDePasse\":\"" + motDePasse + "\"}");
    }

    private Utilisateur compte(String email, Role role, StatutCompte statut) {
        Utilisateur utilisateur = new Utilisateur("Kaboré", "Awa", email, role, statut);
        utilisateur.setMotDePasse(encodeurMotDePasse.encode(MOT_DE_PASSE));
        return utilisateurDepot.saveAndFlush(utilisateur);
    }
}
