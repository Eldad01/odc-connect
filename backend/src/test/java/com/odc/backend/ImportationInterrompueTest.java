package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doCallRealMethod;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import com.odc.backend.service.EcritureLotsParticipants;

/**
 * Importation arrêtée au 3e lot, avec de vraies transactions validées : les comptes
 * des lots 1 et 2 sont annulés avec le reste, la réponse est l'erreur d'origine (500),
 * et seule la trace PARTICIPANTS_IMPORT_ANNULE reste en base.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ImportationInterrompueTest {

    private static final String ADMIN = "chef.import.interrompu@exemple.com";
    private static final String FORMATION = "Formation import interrompu";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbc;
    @MockitoSpyBean
    private EcritureLotsParticipants ecriture;

    @AfterEach
    void nettoyer() {
        jdbc.update("DELETE FROM journal_admin WHERE admin_id IN (SELECT id FROM utilisateur WHERE email = ?)", ADMIN);
        jdbc.update("DELETE FROM utilisateur WHERE email = ? OR email LIKE 'interrompu%@exemple.com'", ADMIN);
        jdbc.update("DELETE FROM formation WHERE intitule = ?", FORMATION);
    }

    @Test
    void lesLotsDejaEcritsSontAnnulesEtLaTraceDitOuLImportSEstArrete() throws Exception {
        long adminId = jdbc.queryForObject("INSERT INTO utilisateur (nom, prenom, email, role, statut) "
                + "VALUES ('Admin', 'Chef', ?, 'ADMIN', 'ACTIF') RETURNING id", Long.class, ADMIN);
        jdbc.update("INSERT INTO formation (intitule) VALUES (?)", FORMATION);
        StringBuilder csv = new StringBuilder("nom;prenom;email;formation;statut\n");
        for (int i = 1; i <= 450; i++) {
            csv.append("Nom;Prenom;interrompu").append(i).append("@exemple.com;").append(FORMATION)
                    .append(";TERMINEE\n");
        }
        doCallRealMethod().doCallRealMethod().doThrow(new IllegalStateException("Panne au 3e lot"))
                .when(ecriture).insererParcoursEtPeriodes(anyList());

        mockMvc.perform(multipart("/participants/importation")
                .file(new MockMultipartFile("fichier", "participants.csv", "text/csv",
                        csv.toString().getBytes(StandardCharsets.UTF_8)))
                .with(jwt().jwt(jeton -> jeton.subject(ADMIN).claim("role", "ADMIN"))
                        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("Une erreur interne est survenue. Réessayez plus tard."));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM utilisateur WHERE email LIKE 'interrompu%@exemple.com'",
                Long.class)).isZero();
        assertThat(jdbc.queryForList("SELECT action || ' ' || (detail ->> 'lignesTraitees') || ' '"
                + " || (detail ->> 'rejetes') FROM journal_admin WHERE admin_id = ?", String.class, adminId))
                .containsExactly("PARTICIPANTS_IMPORT_ANNULE 400 0");
    }
}
