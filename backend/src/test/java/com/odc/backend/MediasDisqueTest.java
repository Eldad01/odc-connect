package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import org.springframework.transaction.support.TransactionTemplate;

import com.jayway.jsonpath.JsonPath;
import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.service.StockageMediasGroupes;
import com.odc.backend.service.StockagePdfPublications;

/**
 * Lot 14, étape B : les PDF des publications, la bannière et les photos des
 * groupes ne restent pas sur le disque. Sans @Transactional : les requêtes sont
 * réellement validées, ce qui déclenche l'effacement « après validation ».
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class MediasDisqueTest {

    private static final Path PUBLICATIONS = creerDossierTemporaire("odc-disque-publications");
    private static final Path GROUPES = creerDossierTemporaire("odc-disque-groupes");
    private static final byte[] PDF = "%PDF-1.7\n% programme\n".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] PNG = { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13 };
    private static final String EMAIL = "admin-medias-disque@exemple.com";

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
    @Autowired
    private TransactionTemplate transactions;
    @Autowired
    private StockagePdfPublications stockagePdf;
    @Autowired
    private StockageMediasGroupes stockageGroupes;

    private Utilisateur admin;
    private Formation formation;
    private Groupe groupe;
    private Long entraide;

    @DynamicPropertySource
    static void dossiers(DynamicPropertyRegistry registre) {
        registre.add("app.publications.dossier", PUBLICATIONS::toString);
        registre.add("app.groupes.dossier", GROUPES::toString);
    }

    private static Path creerDossierTemporaire(String prefixe) {
        try {
            return Files.createTempDirectory(prefixe);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @BeforeEach
    void preparer() {
        admin = utilisateurDepot.save(new Utilisateur("Admin", "Disque", EMAIL, Role.ADMIN, StatutCompte.ACTIF));
        formation = formationDepot.save(new Formation("Formation médias disque"));
        groupe = groupeDepot.save(new Groupe(formation, "Groupe médias disque", null, LocalDateTime.now()));
        entraide = jdbc.queryForObject("SELECT id FROM categorie_publication WHERE libelle = 'Entraide'", Long.class);
    }

    @AfterEach
    void nettoyer() {
        jdbc.update("DELETE FROM publication WHERE auteur_id = ?", admin.getId());
        jdbc.update("DELETE FROM groupe WHERE formation_id = ?", formation.getId());
        jdbc.update("DELETE FROM journal_admin WHERE admin_id = ?", admin.getId());
        jdbc.update("DELETE FROM formation WHERE id = ?", formation.getId());
        jdbc.update("DELETE FROM utilisateur WHERE id = ?", admin.getId());
    }

    private RequestPostProcessor connecte() {
        return jwt().jwt(jeton -> jeton.subject(EMAIL).claim("id", admin.getId()).claim("role", "ADMIN"))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    private static Long id(ResultActions resultat) throws Exception {
        return ((Number) JsonPath.read(resultat.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
    }

    private static List<Path> fichiers(Path dossier) throws IOException {
        try (Stream<Path> liste = Files.list(dossier)) {
            return liste.toList();
        }
    }

    private MockMultipartFile partie(String enPlus) {
        return new MockMultipartFile("publication", "", MediaType.APPLICATION_JSON_VALUE,
                ("{\"categorieId\":" + entraide + ",\"texte\":\"Programme\"" + enPlus + "}")
                        .getBytes(StandardCharsets.UTF_8));
    }

    private static MockMultipartFile pdf(String nom) {
        return new MockMultipartFile("fichier", nom, MediaType.APPLICATION_PDF_VALUE, PDF);
    }

    private static MockMultipartFile png() {
        return new MockMultipartFile("image", "image.png", "image/png", PNG);
    }

    private Long publierAvecPdf() throws Exception {
        return id(mockMvc.perform(multipart("/publications").file(partie("")).file(pdf("programme.pdf"))
                .with(connecte()))
                .andExpect(status().isCreated()));
    }

    // ---------------------------------------------------------------- publications

    @Test
    void remplacerOuRetirerLePdfDUnePublicationEffaceLAncienFichier() throws Exception {
        List<Path> avant = fichiers(PUBLICATIONS);
        Long id = publierAvecPdf();
        assertThat(fichiers(PUBLICATIONS)).hasSize(avant.size() + 1);

        mockMvc.perform(multipart(HttpMethod.PUT, "/publications/{id}", id).file(partie(""))
                .file(pdf("v2.pdf")).with(connecte()))
                .andExpect(status().isOk());
        assertThat(fichiers(PUBLICATIONS)).hasSize(avant.size() + 1);

        mockMvc.perform(put("/publications/{id}", id).with(connecte()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"categorieId\":" + entraide + ",\"texte\":\"Programme\",\"retirerFichier\":true}"))
                .andExpect(status().isOk());
        assertThat(fichiers(PUBLICATIONS)).containsExactlyInAnyOrderElementsOf(avant);
    }

    @Test
    void supprimerUnePublicationEffaceSonPdf() throws Exception {
        List<Path> avant = fichiers(PUBLICATIONS);
        Long id = publierAvecPdf();
        assertThat(fichiers(PUBLICATIONS)).hasSize(avant.size() + 1);

        mockMvc.perform(delete("/publications/{id}", id).with(connecte())).andExpect(status().isNoContent());
        assertThat(fichiers(PUBLICATIONS)).containsExactlyInAnyOrderElementsOf(avant);
    }

    // ---------------------------------------------------------------- groupes

    @Test
    void remplacerOuRetirerLaBanniereEffaceLAncienFichier() throws Exception {
        List<Path> avant = fichiers(GROUPES);
        mockMvc.perform(multipart(HttpMethod.PUT, "/groupes/{id}/banniere", groupe.getId()).file(png())
                .with(connecte())).andExpect(status().isOk());
        assertThat(fichiers(GROUPES)).hasSize(avant.size() + 1);

        mockMvc.perform(multipart(HttpMethod.PUT, "/groupes/{id}/banniere", groupe.getId()).file(png())
                .with(connecte())).andExpect(status().isOk());
        assertThat(fichiers(GROUPES)).hasSize(avant.size() + 1);

        mockMvc.perform(delete("/groupes/{id}/banniere", groupe.getId()).with(connecte()))
                .andExpect(status().isNoContent());
        assertThat(fichiers(GROUPES)).containsExactlyInAnyOrderElementsOf(avant);
    }

    @Test
    void supprimerUnePhotoEffaceSonFichier() throws Exception {
        List<Path> avant = fichiers(GROUPES);
        Long photo = id(mockMvc.perform(multipart("/groupes/{id}/photos", groupe.getId()).file(png())
                .with(connecte())).andExpect(status().isCreated()));
        assertThat(fichiers(GROUPES)).hasSize(avant.size() + 1);

        mockMvc.perform(delete("/groupes/{id}/photos/{p}", groupe.getId(), photo).with(connecte()))
                .andExpect(status().isNoContent());
        assertThat(fichiers(GROUPES)).containsExactlyInAnyOrderElementsOf(avant);
    }

    @Test
    void supprimerLeGroupeEffaceSaBanniereEtSesPhotos() throws Exception {
        List<Path> avant = fichiers(GROUPES);
        mockMvc.perform(multipart(HttpMethod.PUT, "/groupes/{id}/banniere", groupe.getId()).file(png())
                .with(connecte())).andExpect(status().isOk());
        mockMvc.perform(multipart("/groupes/{id}/photos", groupe.getId()).file(png()).with(connecte()))
                .andExpect(status().isCreated());
        mockMvc.perform(multipart("/groupes/{id}/photos", groupe.getId()).file(png()).with(connecte()))
                .andExpect(status().isCreated());
        assertThat(fichiers(GROUPES)).hasSize(avant.size() + 3);

        mockMvc.perform(delete("/groupes/{id}", groupe.getId()).with(connecte())).andExpect(status().isNoContent());
        assertThat(fichiers(GROUPES)).containsExactlyInAnyOrderElementsOf(avant);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM photo_groupe WHERE groupe_id = ?", Long.class,
                groupe.getId())).isZero();
    }

    // ---------------------------------------------------------------- annulation

    @Test
    void unFichierEcritDansUneTransactionAnnuleeEstEfface() throws Exception {
        List<Path> publications = fichiers(PUBLICATIONS);
        List<Path> groupes = fichiers(GROUPES);

        transactions.executeWithoutResult(etat -> {
            stockagePdf.stocker(pdf("annule.pdf"));
            stockageGroupes.stocker(png());
            assertThat(fichiersSansErreur(PUBLICATIONS)).hasSize(publications.size() + 1);
            assertThat(fichiersSansErreur(GROUPES)).hasSize(groupes.size() + 1);
            etat.setRollbackOnly();
        });

        assertThat(fichiers(PUBLICATIONS)).containsExactlyInAnyOrderElementsOf(publications);
        assertThat(fichiers(GROUPES)).containsExactlyInAnyOrderElementsOf(groupes);
    }

    private static List<Path> fichiersSansErreur(Path dossier) {
        try {
            return fichiers(dossier);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
