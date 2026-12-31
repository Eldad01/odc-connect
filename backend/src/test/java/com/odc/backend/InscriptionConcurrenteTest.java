package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;

/**
 * Le quota d'un lien tient en concurrence : 6 inscriptions lancées en même temps
 * sur un lien à 2 utilisations créent exactement 2 comptes. Sans @Transactional :
 * chaque inscription est une vraie transaction, comme en production.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class InscriptionConcurrenteTest {

    private static final String EMAIL_ADMIN = "admin-concurrence@exemple.com";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UtilisateurDepot utilisateurDepot;
    @Autowired
    private FormationDepot formationDepot;
    @Autowired
    private GroupeDepot groupeDepot;
    @Autowired
    private JdbcTemplate jdbc;

    private Utilisateur admin;
    private Groupe groupe;

    @BeforeEach
    void preparer() {
        admin = utilisateurDepot.save(new Utilisateur("Admin", "Concurrence", EMAIL_ADMIN, Role.ADMIN,
                StatutCompte.ACTIF));
        Formation formation = formationDepot.save(new Formation("Formation concurrence"));
        groupe = groupeDepot.save(new Groupe(formation, "Groupe concurrence", null, LocalDateTime.now()));
    }

    @AfterEach
    void nettoyer() {
        List<Long> comptes = jdbc.queryForList("SELECT id FROM utilisateur WHERE email LIKE 'concurrent%'", Long.class);
        for (Long id : comptes) {
            jdbc.update("DELETE FROM jeton WHERE utilisateur_id = ?", id);
            jdbc.update("DELETE FROM periode_parcours WHERE parcours_id IN (SELECT id FROM parcours WHERE participant_id = ?)", id);
            jdbc.update("DELETE FROM parcours WHERE participant_id = ?", id);
            jdbc.update("DELETE FROM parametres_notification WHERE participant_id = ?", id);
            jdbc.update("DELETE FROM membre_groupe WHERE utilisateur_id = ?", id);
            jdbc.update("DELETE FROM utilisateur WHERE id = ?", id);
        }
        jdbc.update("DELETE FROM lien_invitation WHERE groupe_id = ?", groupe.getId());
        jdbc.update("DELETE FROM groupe WHERE id = ?", groupe.getId());
        jdbc.update("DELETE FROM formation WHERE id = ?", groupe.getFormation().getId());
        jdbc.update("DELETE FROM utilisateur WHERE id = ?", admin.getId());
    }

    @Test
    void leQuotaNEstJamaisDepasseMemeEnMemeTemps() throws Exception {
        String reponse = mockMvc.perform(post("/invitations/liens")
                .with(jwt().jwt(j -> j.subject(EMAIL_ADMIN).claim("id", admin.getId()).claim("role", "ADMIN"))
                        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"groupeId\":" + groupe.getId() + ",\"statutFormation\":\"EN_COURS\",\"type\":\"CAMPAGNE\","
                        + "\"dureeJours\":1,\"utilisationsMax\":2}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String url = com.jayway.jsonpath.JsonPath.read(reponse, "$.url");
        String jeton = url.substring(url.indexOf("#jeton=") + 7);

        int nombre = 6;
        CountDownLatch depart = new CountDownLatch(1);
        ExecutorService fils = Executors.newFixedThreadPool(nombre);
        List<Future<Integer>> resultats = new ArrayList<>();
        for (int i = 0; i < nombre; i++) {
            int n = i;
            Callable<Integer> inscription = () -> {
                depart.await();
                return mockMvc.perform(post("/invitations/inscription")
                        .with(requete -> {
                            requete.setRemoteAddr("192.0.2." + (n + 100));
                            return requete;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jeton\":\"" + jeton + "\",\"prenom\":\"P" + n + "\",\"nom\":\"Concurrent\","
                                + "\"email\":\"concurrent" + n + "@exemple.com\",\"telephone\":\"+2267090000" + n
                                + "\",\"motDePasse\":\"motdepasse\",\"charteAcceptee\":true}"))
                        .andReturn().getResponse().getStatus();
            };
            resultats.add(fils.submit(inscription));
        }
        depart.countDown();
        List<Integer> codes = new ArrayList<>();
        for (Future<Integer> resultat : resultats) {
            codes.add(resultat.get());
        }
        fils.shutdown();

        assertThat(codes).filteredOn(code -> code == 201).hasSize(2);
        assertThat(codes).filteredOn(code -> code == 410).hasSize(nombre - 2);
        assertThat(jdbc.queryForObject("SELECT utilisations FROM lien_invitation WHERE groupe_id = ?", Integer.class,
                groupe.getId())).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM utilisateur WHERE email LIKE 'concurrent%'", Long.class))
                .isEqualTo(2);
    }
}
