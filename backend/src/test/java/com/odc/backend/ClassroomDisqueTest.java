package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;

/**
 * Les PDF du Classroom ne restent pas sur le disque. Sans @Transactional : les
 * requêtes sont réellement validées, ce qui déclenche l'effacement « après validation ».
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ClassroomDisqueTest {

    private static final Path DOSSIER = creerDossierTemporaire();
    private static final byte[] PDF = "%PDF-1.7\n% cours\n".getBytes(StandardCharsets.US_ASCII);
    private static final String EMAIL = "admin-classroom-disque@exemple.com";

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

    @DynamicPropertySource
    static void dossierClassroom(DynamicPropertyRegistry registre) {
        registre.add("app.classroom.dossier", DOSSIER::toString);
    }

    private static Path creerDossierTemporaire() {
        try {
            return Files.createTempDirectory("odc-classroom-disque");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @BeforeEach
    void preparer() {
        admin = utilisateurDepot.save(new Utilisateur("Admin", "Classroom", EMAIL, Role.ADMIN, StatutCompte.ACTIF));
        Formation formation = formationDepot.save(new Formation("Formation Classroom disque"));
        groupe = groupeDepot.save(new Groupe(formation, "Groupe Classroom disque", null, LocalDateTime.now()));
    }

    @AfterEach
    void nettoyer() {
        jdbc.update("DELETE FROM parcours_groupe WHERE groupe_id = ?", groupe.getId());
        jdbc.update("DELETE FROM groupe WHERE id = ?", groupe.getId());
        jdbc.update("DELETE FROM formation WHERE id = ?", groupe.getFormation().getId());
        jdbc.update("DELETE FROM utilisateur WHERE id = ?", admin.getId());
    }

    private RequestPostProcessor connecte() {
        return jwt().jwt(jeton -> jeton.subject(EMAIL).claim("id", admin.getId()).claim("role", "ADMIN"))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    private static Long id(ResultActions resultat) throws Exception {
        String reponse = resultat.andReturn().getResponse().getContentAsString();
        return Long.valueOf(reponse.replaceAll("^\\{\"id\":(\\d+).*$", "$1"));
    }

    private Long module() throws Exception {
        return id(mockMvc.perform(post("/groupes/{id}/classroom/modules", groupe.getId()).with(connecte())
                .contentType(MediaType.APPLICATION_JSON).content("{\"titre\":\"Module\"}"))
                .andExpect(status().isCreated()));
    }

    private MockMultipartFile partie() {
        return new MockMultipartFile("ressource", "", MediaType.APPLICATION_JSON_VALUE,
                "{\"type\":\"PDF\",\"titre\":\"Support\"}".getBytes(StandardCharsets.UTF_8));
    }

    private Long ressourcePdf(Long moduleId) throws Exception {
        return id(mockMvc.perform(multipart("/classroom/modules/{id}/ressources", moduleId).file(partie())
                .file(new MockMultipartFile("pdf", "support.pdf", MediaType.APPLICATION_PDF_VALUE, PDF))
                .with(connecte()))
                .andExpect(status().isCreated()));
    }

    private static List<Path> fichiers() throws IOException {
        try (Stream<Path> liste = Files.list(DOSSIER)) {
            return liste.toList();
        }
    }

    @Test
    void supprimerUneRessourceOuRemplacerSonPdfEffaceLeFichier() throws Exception {
        List<Path> avant = fichiers();
        Long ressource = ressourcePdf(module());
        assertThat(fichiers()).hasSize(avant.size() + 1);

        mockMvc.perform(multipart(HttpMethod.PUT, "/ressources/{id}", ressource).file(partie())
                .file(new MockMultipartFile("pdf", "v2.pdf", MediaType.APPLICATION_PDF_VALUE, PDF))
                .with(connecte()))
                .andExpect(status().isOk());
        assertThat(fichiers()).hasSize(avant.size() + 1);

        mockMvc.perform(delete("/ressources/{id}", ressource).with(connecte())).andExpect(status().isNoContent());
        assertThat(fichiers()).containsExactlyInAnyOrderElementsOf(avant);
    }

    @Test
    void supprimerUnModuleEffaceLesFichiersDeSesRessources() throws Exception {
        List<Path> avant = fichiers();
        Long module = module();
        ressourcePdf(module);
        ressourcePdf(module);
        assertThat(fichiers()).hasSize(avant.size() + 2);

        mockMvc.perform(delete("/classroom/modules/{id}", module).with(connecte())).andExpect(status().isNoContent());
        assertThat(fichiers()).containsExactlyInAnyOrderElementsOf(avant);
    }

    @Test
    void supprimerLeParcoursEffaceTousSesFichiers() throws Exception {
        List<Path> avant = fichiers();
        ressourcePdf(module());
        ressourcePdf(module());
        assertThat(fichiers()).hasSize(avant.size() + 2);

        mockMvc.perform(delete("/groupes/{id}/classroom", groupe.getId()).with(connecte()))
                .andExpect(status().isNoContent());
        assertThat(fichiers()).containsExactlyInAnyOrderElementsOf(avant);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM module_classroom WHERE groupe_id = ?", Long.class,
                groupe.getId())).isZero();
    }
}
