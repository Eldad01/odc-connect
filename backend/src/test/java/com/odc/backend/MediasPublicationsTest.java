package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Arrays;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.odc.backend.depot.CategoriePublicationDepot;
import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.MembreGroupeDepot;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.MembreGroupe;
import com.odc.backend.entite.RoleGroupe;
import com.odc.backend.entite.Utilisateur;

/**
 * Lot 14, étape B : pièces jointes « vidéo » (lien https) et « fichier » (PDF de
 * 10 Mo) des publications, une seule pièce jointe par publication.
 */
class MediasPublicationsTest extends BaseMessagerieTest {

    private static final Path DOSSIER = creerDossierTemporaire();
    private static final byte[] PDF = "%PDF-1.7\n% programme\n".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] PNG = { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13 };

    @Autowired
    private CategoriePublicationDepot categorieDepot;
    @Autowired
    private GroupeDepot groupeDepot;
    @Autowired
    private MembreGroupeDepot membreDepot;

    private Utilisateur awa;
    private Utilisateur exterieur;
    private Groupe groupe;
    private Long entraide;

    @DynamicPropertySource
    static void dossier(DynamicPropertyRegistry registre) {
        registre.add("app.publications.dossier", DOSSIER::toString);
    }

    private static Path creerDossierTemporaire() {
        try {
            return Files.createTempDirectory("odc-medias-publications");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @BeforeEach
    void preparer() {
        awa = participant("AwaMedias");
        exterieur = participant("ExterieurMedias");
        groupe = groupeDepot.saveAndFlush(new Groupe(formation("Formation médias publications"),
                "Groupe médias publications", null, LocalDateTime.now()));
        membreDepot.saveAndFlush(new MembreGroupe(groupe, awa, RoleGroupe.MEMBRE, LocalDateTime.now()));
        entraide = categorieDepot.findAllByOrderByOrdreAscIdAsc().stream()
                .filter(c -> c.getLibelle().equals("Entraide")).findFirst().orElseThrow().getId();
    }

    private String json(String enPlus) {
        return "{\"categorieId\":" + entraide + ",\"groupeId\":" + groupe.getId() + ",\"texte\":\"Bonjour\""
                + enPlus + "}";
    }

    private ResultActions publierJson(String enPlus) throws Exception {
        return mockMvc.perform(post("/publications").with(connecte(awa))
                .contentType(MediaType.APPLICATION_JSON).content(json(enPlus)));
    }

    private MockMultipartFile partie(String enPlus) {
        return new MockMultipartFile("publication", "", MediaType.APPLICATION_JSON_VALUE,
                json(enPlus).getBytes(StandardCharsets.UTF_8));
    }

    private static MockMultipartFile fichier(String nom, byte[] contenu) {
        return new MockMultipartFile("fichier", nom, MediaType.APPLICATION_PDF_VALUE, contenu);
    }

    private ResultActions publierAvecFichier(MockMultipartFile fichier) throws Exception {
        return mockMvc.perform(multipart("/publications").file(partie("")).file(fichier).with(connecte(awa)));
    }

    private static Long id(ResultActions resultat) throws Exception {
        return ((Number) JsonPath.read(resultat.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
    }

    // ---------------------------------------------------------------- vidéo

    @Test
    void uneVideoEstUnLienHttpsAvecUneDureeFacultative() throws Exception {
        publierJson(",\"videoUrl\":\"https://www.youtube.com/watch?v=abc\",\"videoDureeMinutes\":12")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.video.url").value("https://www.youtube.com/watch?v=abc"))
                .andExpect(jsonPath("$.video.dureeMinutes").value(12))
                .andExpect(jsonPath("$.fichier").doesNotExist());

        publierJson(",\"videoUrl\":\"https://vimeo.com/42\"")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.video.url").value("https://vimeo.com/42"))
                .andExpect(jsonPath("$.video.dureeMinutes").doesNotExist());

        publierJson("").andExpect(status().isCreated()).andExpect(jsonPath("$.video").doesNotExist());
    }

    @Test
    void uneVideoEnHttpOuUneDureeSansLienSontRefusees() throws Exception {
        publierJson(",\"videoUrl\":\"http://www.youtube.com/watch?v=abc\"")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le lien de la vidéo doit être une adresse https valide."));
        publierJson(",\"videoDureeMinutes\":12")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("La durée de la vidéo demande un lien de vidéo."));
        publierJson(",\"videoUrl\":\"https://vimeo.com/42\",\"videoDureeMinutes\":0")
                .andExpect(status().isBadRequest());
    }

    @Test
    void uneSeulePieceJointeParPublication() throws Exception {
        publierJson(",\"videoUrl\":\"https://vimeo.com/42\",\"lien\":\"https://angular.dev\"")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("une vidéo ou un fichier")));

        mockMvc.perform(multipart("/publications").file(partie(",\"videoUrl\":\"https://vimeo.com/42\""))
                .file(fichier("programme.pdf", PDF)).with(connecte(awa)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(multipart("/publications").file(partie("")).file(fichier("programme.pdf", PDF))
                .file(new MockMultipartFile("image", "photo.png", "image/png", PNG)).with(connecte(awa)))
                .andExpect(status().isBadRequest());

        Long id = id(publierAvecFichier(fichier("programme.pdf", PDF)).andExpect(status().isCreated()));
        mockMvc.perform(put("/publications/{id}", id).with(connecte(awa)).contentType(MediaType.APPLICATION_JSON)
                .content(json(",\"videoUrl\":\"https://vimeo.com/42\"")))
                .andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------------- fichier PDF

    @Test
    void unPdfJointSeTelechargeAvecCacheEtEtag() throws Exception {
        Long id = id(publierAvecFichier(fichier("Programme atelier.pdf", PDF))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fichier.nomOrigine").value("Programme atelier.pdf"))
                .andExpect(jsonPath("$.fichier.taille").value(PDF.length))
                .andExpect(jsonPath("$.image").doesNotExist()));

        mockMvc.perform(get("/publications/{id}", id).with(connecte(awa)))
                .andExpect(jsonPath("$.fichier.url").value("/publications/" + id + "/fichier"));

        MvcResult telechargement = mockMvc.perform(get("/publications/{id}/fichier", id).with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(content().bytes(PDF))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "max-age=86400, private"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("attachment")))
                .andReturn();
        String etag = telechargement.getResponse().getHeader(HttpHeaders.ETAG);
        assertThat(etag).isNotBlank();

        mockMvc.perform(get("/publications/{id}/fichier", id).with(connecte(awa))
                .header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified());

        // Un nouveau PDF change l'ETag.
        mockMvc.perform(multipart(HttpMethod.PUT, "/publications/{id}", id).file(partie(""))
                .file(fichier("v2.pdf", PDF)).with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fichier.nomOrigine").value("v2.pdf"));
        mockMvc.perform(get("/publications/{id}/fichier", id).with(connecte(awa))
                .header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, org.hamcrest.Matchers.not(etag)));
    }

    @Test
    void unFichierQuiNestPasUnPdfOuTropLourdEstRefuse() throws Exception {
        publierAvecFichier(fichier("faux.pdf", PNG))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le fichier joint doit être un PDF."));

        byte[] tropLourd = Arrays.copyOf(PDF, 10 * 1024 * 1024 + 1);
        publierAvecFichier(fichier("gros.pdf", tropLourd))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le fichier ne doit pas dépasser 10 Mo."));

        byte[] dixMo = Arrays.copyOf(PDF, 10 * 1024 * 1024);
        publierAvecFichier(fichier("limite.pdf", dixMo)).andExpect(status().isCreated());
    }

    @Test
    void retirerLeFichierEtVoirLeFichierDUnGroupeInvisible() throws Exception {
        Long id = id(publierAvecFichier(fichier("programme.pdf", PDF)).andExpect(status().isCreated()));

        mockMvc.perform(get("/publications/{id}/fichier", id).with(connecte(exterieur)))
                .andExpect(status().isNotFound());

        mockMvc.perform(put("/publications/{id}", id).with(connecte(awa)).contentType(MediaType.APPLICATION_JSON)
                .content(json(",\"retirerFichier\":true")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fichier").doesNotExist());
        mockMvc.perform(get("/publications/{id}/fichier", id).with(connecte(awa)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Cette publication n'a pas de fichier."));
    }
}
