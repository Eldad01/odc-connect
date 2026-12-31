package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.odc.backend.depot.CategoriePublicationDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;

/**
 * Les fichiers des images ne restent pas sur le disque. Sans @Transactional : les
 * requêtes sont réellement validées, comme en production, ce qui déclenche
 * l'effacement « après validation » (impossible dans un test annulé à la fin).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ImagesPublicationsDisqueTest {

    private static final Path DOSSIER_IMAGES = creerDossierTemporaire();
    private static final byte[] PNG = { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13 };
    private static final byte[] WEBP = "RIFF\0\0\0\0WEBPVP8 ".getBytes(StandardCharsets.ISO_8859_1);
    private static final String EMAIL = "admin-images-disque@exemple.com";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UtilisateurDepot utilisateurDepot;
    @Autowired
    private CategoriePublicationDepot categorieDepot;
    @Autowired
    private JdbcTemplate jdbc;

    private Utilisateur admin;

    @DynamicPropertySource
    static void dossierImages(DynamicPropertyRegistry registre) {
        registre.add("app.publications.dossier", DOSSIER_IMAGES::toString);
    }

    private static Path creerDossierTemporaire() {
        try {
            return Files.createTempDirectory("odc-images-disque");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @BeforeEach
    void creerAdmin() {
        admin = utilisateurDepot.save(new Utilisateur("Admin", "Images", EMAIL, Role.ADMIN, StatutCompte.ACTIF));
    }

    @AfterEach
    void nettoyer() {
        jdbc.update("DELETE FROM publication WHERE auteur_id = ?", admin.getId());
        jdbc.update("DELETE FROM utilisateur WHERE id = ?", admin.getId());
    }

    private RequestPostProcessor connecte() {
        return jwt().jwt(jeton -> jeton.subject(EMAIL).claim("id", admin.getId()).claim("role", "ADMIN"))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    private MockMultipartFile partiePublication(String texte) {
        Long entraide = categorieDepot.findAllByOrderByOrdreAscIdAsc().stream()
                .filter(c -> c.getLibelle().equals("Entraide")).findFirst().orElseThrow().getId();
        return new MockMultipartFile("publication", "", MediaType.APPLICATION_JSON_VALUE,
                ("{\"categorieId\":" + entraide + ",\"texte\":\"" + texte + "\"}").getBytes(StandardCharsets.UTF_8));
    }

    private static List<Path> fichiers() throws IOException {
        try (Stream<Path> liste = Files.list(DOSSIER_IMAGES)) {
            return liste.toList();
        }
    }

    @Test
    void supprimerUnePublicationEffaceSonImageDuDisque() throws Exception {
        List<Path> avant = fichiers();
        String reponse = mockMvc.perform(multipart("/publications").file(partiePublication("Photo"))
                .file(new MockMultipartFile("image", "photo.png", "image/png", PNG)).with(connecte()))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Long id = Long.valueOf(reponse.replaceAll("^\\{\"id\":(\\d+).*$", "$1"));
        assertThat(fichiers()).hasSize(avant.size() + 1);

        mockMvc.perform(delete("/publications/{id}", id).with(connecte())).andExpect(status().isNoContent());

        assertThat(fichiers()).containsExactlyInAnyOrderElementsOf(avant);
    }

    @Test
    void remplacerOuRetirerLImageEffaceLAncienFichier() throws Exception {
        List<Path> avant = fichiers();
        String reponse = mockMvc.perform(multipart("/publications").file(partiePublication("Photo"))
                .file(new MockMultipartFile("image", "photo.png", "image/png", PNG)).with(connecte()))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Long id = Long.valueOf(reponse.replaceAll("^\\{\"id\":(\\d+).*$", "$1"));

        mockMvc.perform(multipart(HttpMethod.PUT, "/publications/{id}", id).file(partiePublication("Nouvelle photo"))
                .file(new MockMultipartFile("image", "photo.webp", "image/webp", WEBP)).with(connecte()))
                .andExpect(status().isOk());
        assertThat(fichiers()).hasSize(avant.size() + 1);

        Long entraide = categorieDepot.findAllByOrderByOrdreAscIdAsc().stream()
                .filter(c -> c.getLibelle().equals("Entraide")).findFirst().orElseThrow().getId();
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/publications/{id}", id)
                .with(connecte()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"categorieId\":" + entraide + ",\"texte\":\"Sans photo\",\"retirerImage\":true}"))
                .andExpect(status().isOk());
        assertThat(fichiers()).containsExactlyInAnyOrderElementsOf(avant);
    }
}
