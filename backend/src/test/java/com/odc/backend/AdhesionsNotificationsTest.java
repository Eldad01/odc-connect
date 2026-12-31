package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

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
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.jayway.jsonpath.JsonPath;
import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;

/**
 * Notifications ADHESION_ACCEPTEE et ADHESION_REFUSEE (lot 10), de bout en
 * bout. Sans @Transactional : elles sont créées après la validation en base.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AdhesionsNotificationsTest {

    private static final AtomicInteger NUMERO = new AtomicInteger();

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

    private final List<Long> comptes = new ArrayList<>();
    private Formation formation;
    private Groupe groupe;
    private Utilisateur admin;
    private Utilisateur awa;
    private Utilisateur moussa;

    @BeforeEach
    void preparer() {
        int n = NUMERO.incrementAndGet();
        formation = formationDepot.save(new Formation("Formation adhésions " + n));
        groupe = groupeDepot.save(new Groupe(formation, "Full Stack 2026 N" + n, null, LocalDateTime.now()));
        admin = compte("Admin", Role.ADMIN, n);
        awa = compte("Awa", Role.PARTICIPANT, n);
        moussa = compte("Moussa", Role.PARTICIPANT, n);
    }

    @AfterEach
    void nettoyer() throws InterruptedException {
        Thread.sleep(300); // laisse finir les notifications en arrière-plan
        jdbc.update("DELETE FROM groupe WHERE id = ?", groupe.getId());
        for (Long id : comptes) {
            jdbc.update("DELETE FROM utilisateur WHERE id = ?", id);
        }
        jdbc.update("DELETE FROM formation WHERE id = ?", formation.getId());
    }

    @Test
    void leDemandeurEstPrevenuDeLAcceptationEtDuRefusAvecLeMotif() throws Exception {
        traiter(demander(awa), "{\"decision\":\"ACCEPTEE\"}");
        traiter(demander(moussa), "{\"decision\":\"REFUSEE\",\"motif\":\"Réservé à la promotion 2026\"}");
        attendre(awa, "ADHESION_ACCEPTEE");
        attendre(moussa, "ADHESION_REFUSEE");

        mockMvc.perform(get("/notifications").with(connecte(awa))).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].type").value("ADHESION_ACCEPTEE"))
                .andExpect(jsonPath("$.content[0].personne.prenom").value("Admin"))
                .andExpect(jsonPath("$.content[0].personne.email").doesNotExist())
                .andExpect(jsonPath("$.content[0].groupe.intitule").value(groupe.getIntitule()))
                .andExpect(jsonPath("$.content[0].motif").doesNotExist());
        mockMvc.perform(get("/notifications").with(connecte(moussa)))
                .andExpect(jsonPath("$.content[0].type").value("ADHESION_REFUSEE"))
                .andExpect(jsonPath("$.content[0].motif").value("Réservé à la promotion 2026"));
        mockMvc.perform(get("/notifications/non-lues").with(connecte(moussa)))
                .andExpect(jsonPath("$.nombre").value(1));
        mockMvc.perform(post("/notifications/tout-lire").with(connecte(moussa))).andExpect(status().is2xxSuccessful());
        mockMvc.perform(get("/notifications/non-lues").with(connecte(moussa)))
                .andExpect(jsonPath("$.nombre").value(0));
        assertThat(nombre(admin, "ADHESION_ACCEPTEE") + nombre(admin, "ADHESION_REFUSEE")).isZero();
    }

    // ---------------------------------------------------------------- outils

    private Utilisateur compte(String prenom, Role role, int n) {
        Utilisateur compte = utilisateurDepot.save(new Utilisateur("Adhesion", prenom,
                prenom.toLowerCase() + ".adhesion" + n + "@exemple.com", role, StatutCompte.ACTIF));
        comptes.add(compte.getId());
        return compte;
    }

    private static RequestPostProcessor connecte(Utilisateur compte) {
        return jwt().jwt(j -> j.subject(compte.getEmail()).claim("id", compte.getId())
                .claim("role", compte.getRole().name()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + compte.getRole().name()));
    }

    private long demander(Utilisateur moi) throws Exception {
        String json = mockMvc.perform(post("/groupes/{id}/demandes", groupe.getId()).with(connecte(moi)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }

    private void traiter(long demandeId, String corps) throws Exception {
        mockMvc.perform(patch("/demandes-adhesion/{id}", demandeId).with(connecte(admin))
                .contentType(MediaType.APPLICATION_JSON).content(corps)).andExpect(status().isOk());
    }

    private long nombre(Utilisateur compte, String type) {
        return jdbc.queryForObject("SELECT count(*) FROM notification WHERE participant_id = ? AND type = ?",
                Long.class, compte.getId(), type);
    }

    /** Attend (10 s au plus) une notification de ce type pour ce compte. */
    private void attendre(Utilisateur compte, String type) throws InterruptedException {
        for (int i = 0; i < 200 && nombre(compte, type) < 1; i++) {
            Thread.sleep(50);
        }
        assertThat(nombre(compte, type)).as("%s pour %s", type, compte.getPrenom()).isEqualTo(1);
    }
}
