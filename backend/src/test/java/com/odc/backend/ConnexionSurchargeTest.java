package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.concurrent.Semaphore;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.securite.EncodeurMotDePasseLimite;

/**
 * Trop de calculs BCrypt en même temps : 503 au format commun, avec Retry-After: 5,
 * sans bloquer les autres requêtes de l'application.
 * <p>
 * Toutes les places de calcul de l'encodeur sont prises par le test ; l'attente
 * maximale (10 s en production) est raccourcie à 300 ms pour le test.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class ConnexionSurchargeTest {

    private static final String MESSAGE = "Trop de connexions en même temps, réessayez dans quelques secondes.";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private PasswordEncoder encodeurMotDePasse;
    @Autowired
    private UtilisateurDepot utilisateurDepot;

    private Semaphore calculsEnCours;
    private Duration attenteNormale;
    private int placesPrises;
    private Long idAwa;

    @BeforeEach
    void saturer() {
        Utilisateur awa = new Utilisateur("Kaboré", "Awa", "awa@exemple.com", Role.PARTICIPANT, StatutCompte.ACTIF);
        awa.setMotDePasse(encodeurMotDePasse.encode("MotDePasse2026"));
        idAwa = utilisateurDepot.saveAndFlush(awa).getId();

        assertThat(encodeurMotDePasse).isInstanceOf(EncodeurMotDePasseLimite.class);
        calculsEnCours = (Semaphore) ReflectionTestUtils.getField(encodeurMotDePasse, "calculsEnCours");
        attenteNormale = (Duration) ReflectionTestUtils.getField(encodeurMotDePasse, "attenteMax");
        ReflectionTestUtils.setField(encodeurMotDePasse, "attenteMax", Duration.ofMillis(300));
        placesPrises = calculsEnCours.drainPermits();
    }

    @AfterEach
    void liberer() {
        calculsEnCours.release(placesPrises);
        ReflectionTestUtils.setField(encodeurMotDePasse, "attenteMax", attenteNormale);
    }

    @Test
    void uneConnexionRecoit503AvecRetryAfterQuandTousLesCalculsSontOccupes() throws Exception {
        mockMvc.perform(connexion("awa@exemple.com", "MotDePasse2026"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "5"))
                .andExpect(jsonPath("$.code").value(503))
                .andExpect(jsonPath("$.message").value(MESSAGE));
    }

    @Test
    void uneAdresseInconnueRecoitLaMemeReponse() throws Exception {
        // Même réponse que pour un compte existant : on ne devine pas les comptes
        mockMvc.perform(connexion("inconnu@exemple.com", "MotDePasse2026"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "5"))
                .andExpect(jsonPath("$.message").value(MESSAGE));
    }

    @Test
    void lesAutresRequetesNeSontPasBloquees() throws Exception {
        long debut = System.nanoTime();

        mockMvc.perform(get("/formations").with(jwt()
                .jwt(j -> j.subject("awa@exemple.com").claim("id", idAwa).claim("role", "PARTICIPANT"))
                .authorities(new SimpleGrantedAuthority("ROLE_PARTICIPANT"))))
                .andExpect(status().isOk());

        // Aucune attente de place de calcul pour une requête qui ne calcule pas BCrypt
        assertThat(Duration.ofNanos(System.nanoTime() - debut)).isLessThan(Duration.ofMillis(300));
    }

    @Test
    void laConnexionRedevientPossibleQuandUnePlaceSeLibere() throws Exception {
        calculsEnCours.release(placesPrises);
        placesPrises = 0;

        mockMvc.perform(connexion("awa@exemple.com", "MotDePasse2026"))
                .andExpect(status().isOk());
    }

    private static RequestBuilder connexion(String email, String motDePasse) {
        return post("/auth/connexion").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"motDePasse\":\"" + motDePasse + "\"}");
    }
}
