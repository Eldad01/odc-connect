package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.MembreGroupeDepot;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.MembreGroupe;
import com.odc.backend.entite.RoleGroupe;
import com.odc.backend.entite.Utilisateur;

/**
 * Lot 14, étape B : bannière, vidéo de présentation et galerie d'un groupe,
 * gérées par l'administrateur et les formateurs du groupe.
 */
class MediasGroupesTest extends BaseMessagerieTest {

    private static final Path DOSSIER = creerDossierTemporaire();
    private static final byte[] PNG = { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13 };
    private static final byte[] WEBP = "RIFF\0\0\0\0WEBPVP8 ".getBytes(StandardCharsets.ISO_8859_1);
    private static final byte[] JPG = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16 };
    private static final byte[] PDF = "%PDF-1.7\n".getBytes(StandardCharsets.US_ASCII);

    @Autowired
    private GroupeDepot groupeDepot;
    @Autowired
    private MembreGroupeDepot membreDepot;

    private Utilisateur administrateur;
    private Utilisateur formateur;
    private Utilisateur membre;
    private Utilisateur exterieur;
    private Groupe groupe;

    @DynamicPropertySource
    static void dossier(DynamicPropertyRegistry registre) {
        registre.add("app.groupes.dossier", DOSSIER::toString);
    }

    private static Path creerDossierTemporaire() {
        try {
            return Files.createTempDirectory("odc-medias-groupes");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @BeforeEach
    void preparer() {
        administrateur = admin("AdminMedias");
        formateur = participant("FormateurMedias");
        membre = participant("MembreMedias");
        exterieur = participant("ExterieurMedias");
        groupe = groupeDepot.saveAndFlush(new Groupe(formation("Formation médias groupes"), "Full Stack médias",
                null, LocalDateTime.now()));
        ajouter(formateur, RoleGroupe.FORMATEUR_REFERENT);
        ajouter(membre, RoleGroupe.MEMBRE);
    }

    private void ajouter(Utilisateur utilisateur, RoleGroupe role) {
        membreDepot.saveAndFlush(new MembreGroupe(groupe, utilisateur, role, LocalDateTime.now()));
    }

    private static MockMultipartFile image(String nom, String type, byte[] contenu) {
        return new MockMultipartFile("image", nom, type, contenu);
    }

    private ResultActions changerBanniere(Utilisateur qui, MockMultipartFile image) throws Exception {
        return mockMvc.perform(multipart(HttpMethod.PUT, "/groupes/{id}/banniere", groupe.getId()).file(image)
                .with(connecte(qui)));
    }

    private ResultActions ajouterPhoto(Utilisateur qui, String legende) throws Exception {
        var requete = multipart("/groupes/{id}/photos", groupe.getId()).file(image("photo.jpg", "image/jpeg", JPG))
                .with(connecte(qui));
        if (legende != null) {
            requete.param("legende", legende);
        }
        return mockMvc.perform(requete);
    }

    private static Long id(ResultActions resultat) throws Exception {
        return ((Number) JsonPath.read(resultat.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
    }

    private ResultActions definirVideo(Utilisateur qui, String json) throws Exception {
        return mockMvc.perform(put("/groupes/{id}/video", groupe.getId()).with(connecte(qui))
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    // ---------------------------------------------------------------- bannière

    @Test
    void laBanniereSeTelechargeAvecCacheEtEtagEtChangeDAdresseQuandElleChange() throws Exception {
        String url = JsonPath.read(changerBanniere(formateur, image("banniere.png", "image/png", PNG))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("PNG"))
                .andExpect(jsonPath("$.url").value(startsWith("/groupes/" + groupe.getId() + "/banniere?v=")))
                .andReturn().getResponse().getContentAsString(), "$.url");

        mockMvc.perform(get("/groupes/{id}", groupe.getId()).with(connecte(membre)))
                .andExpect(jsonPath("$.banniere.url").value(url))
                .andExpect(jsonPath("$.banniere.type").value("PNG"));

        String etag = mockMvc.perform(get("/groupes/{id}/banniere", groupe.getId()).with(connecte(membre)))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(content().bytes(PNG))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "max-age=86400, private"))
                .andReturn().getResponse().getHeader(HttpHeaders.ETAG);
        assertThat(etag).isNotBlank();
        assertThat(url).endsWith("?v=" + etag.replace("\"", ""));

        mockMvc.perform(get("/groupes/{id}/banniere", groupe.getId()).with(connecte(membre))
                .header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified());

        String nouvelle = JsonPath.read(changerBanniere(administrateur, image("b.webp", "image/webp", WEBP))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("WEBP"))
                .andReturn().getResponse().getContentAsString(), "$.url");
        assertThat(nouvelle).isNotEqualTo(url);
        mockMvc.perform(get("/groupes/{id}/banniere", groupe.getId()).with(connecte(membre))
                .header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/groupes/{id}/banniere", groupe.getId()).with(connecte(formateur)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/groupes/{id}/banniere", groupe.getId()).with(connecte(membre)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/groupes/{id}", groupe.getId()).with(connecte(membre)))
                .andExpect(jsonPath("$.banniere").doesNotExist());
    }

    @Test
    void laBanniereRefuseLesMauvaisFormatsEtPlusDeCinqMo() throws Exception {
        changerBanniere(formateur, image("doc.png", "image/png", PDF))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("L'image doit être au format JPG, PNG ou WebP."));
        changerBanniere(formateur, image("gros.png", "image/png", Arrays.copyOf(PNG, 5 * 1024 * 1024 + 1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("L'image ne doit pas dépasser 5 Mo."));
        changerBanniere(formateur, image("limite.png", "image/png", Arrays.copyOf(PNG, 5 * 1024 * 1024)))
                .andExpect(status().isOk());
    }

    @Test
    void seulsLAdministrateurEtLesFormateursGerentLesMedias() throws Exception {
        changerBanniere(membre, image("b.png", "image/png", PNG)).andExpect(status().isForbidden());
        changerBanniere(exterieur, image("b.png", "image/png", PNG)).andExpect(status().isNotFound());
        ajouterPhoto(membre, null).andExpect(status().isForbidden());
        definirVideo(membre, "{\"url\":\"https://vimeo.com/1\"}").andExpect(status().isForbidden());

        // Un simple formateur (pas seulement le référent) gère aussi les médias ;
        // un intervenant ou un modérateur, non.
        Utilisateur autreFormateur = participant("AutreFormateurMedias");
        ajouter(autreFormateur, RoleGroupe.FORMATEUR);
        ajouterPhoto(autreFormateur, null).andExpect(status().isCreated());
        Utilisateur intervenant = participant("IntervenantMedias");
        ajouter(intervenant, RoleGroupe.INTERVENANT);
        ajouterPhoto(intervenant, null).andExpect(status().isForbidden());
        Utilisateur moderateur = participant("ModerateurMedias");
        ajouter(moderateur, RoleGroupe.MODERATEUR);
        ajouterPhoto(moderateur, null).andExpect(status().isForbidden());

        // L'administrateur, même sans être membre.
        ajouterPhoto(administrateur, null).andExpect(status().isCreated());

        // Lecture : membres et administrateur ; 404 pour les autres.
        mockMvc.perform(get("/groupes/{id}/photos", groupe.getId()).with(connecte(membre)))
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(2)));
        mockMvc.perform(get("/groupes/{id}/photos", groupe.getId()).with(connecte(exterieur)))
                .andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------------- vidéo

    @Test
    void laVideoDePresentationAUnAuteurMembreDuGroupe() throws Exception {
        definirVideo(formateur, "{\"url\":\"https://www.youtube.com/watch?v=presentation\",\"dureeMinutes\":8,"
                + "\"auteurId\":" + formateur.getId() + "}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value("https://www.youtube.com/watch?v=presentation"))
                .andExpect(jsonPath("$.dureeMinutes").value(8))
                .andExpect(jsonPath("$.auteur.id").value(formateur.getId()))
                .andExpect(jsonPath("$.auteur.email").doesNotExist())
                .andExpect(jsonPath("$.roleAuteur").value("FORMATEUR_REFERENT"));

        mockMvc.perform(get("/groupes/{id}", groupe.getId()).with(connecte(membre)))
                .andExpect(jsonPath("$.video.dureeMinutes").value(8))
                .andExpect(jsonPath("$.video.auteur.prenom").value("FormateurMedias"));

        definirVideo(formateur, "{\"url\":\"http://www.youtube.com/watch?v=x\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le lien de la vidéo doit être une adresse https valide."));
        definirVideo(formateur, "{\"url\":\"https://vimeo.com/1\",\"auteurId\":" + exterieur.getId() + "}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("L'auteur de la vidéo doit être membre du groupe."));
        definirVideo(formateur, "{\"url\":\"https://vimeo.com/1\",\"dureeMinutes\":0}")
                .andExpect(status().isBadRequest());
        definirVideo(formateur, "{\"dureeMinutes\":5}").andExpect(status().isBadRequest());

        mockMvc.perform(delete("/groupes/{id}/video", groupe.getId()).with(connecte(formateur)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/groupes/{id}", groupe.getId()).with(connecte(membre)))
                .andExpect(jsonPath("$.video").doesNotExist());
    }

    @Test
    void lAuteurDeLaVideoDevientVideSIlQuitteLeGroupe() throws Exception {
        definirVideo(administrateur, "{\"url\":\"https://vimeo.com/1\",\"auteurId\":" + membre.getId() + "}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.auteur.id").value(membre.getId()));

        mockMvc.perform(delete("/groupes/{id}/membres/{u}", groupe.getId(), membre.getId())
                .with(connecte(administrateur)))
                .andExpect(status().isNoContent());
        synchroniser();

        mockMvc.perform(get("/groupes/{id}", groupe.getId()).with(connecte(formateur)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.video.url").value("https://vimeo.com/1"))
                .andExpect(jsonPath("$.video.auteur").doesNotExist())
                .andExpect(jsonPath("$.video.roleAuteur").doesNotExist());
        assertThat(jdbc.queryForObject("SELECT video_auteur_id FROM groupe WHERE id = ?", Long.class,
                groupe.getId())).isNull();
    }

    @Test
    void lAuteurDeLaVideoDevientVideSiSonCompteEstSupprime() throws Exception {
        Utilisateur auteur = participant("AuteurSupprimeMedias");
        ajouter(auteur, RoleGroupe.INTERVENANT);
        definirVideo(formateur, "{\"url\":\"https://vimeo.com/2\",\"auteurId\":" + auteur.getId() + "}")
                .andExpect(status().isOk());
        synchroniser();

        jdbc.update("DELETE FROM membre_groupe WHERE utilisateur_id = ?", auteur.getId());
        jdbc.update("DELETE FROM utilisateur WHERE id = ?", auteur.getId());

        mockMvc.perform(get("/groupes/{id}", groupe.getId()).with(connecte(membre)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.video.url").value("https://vimeo.com/2"))
                .andExpect(jsonPath("$.video.auteur").doesNotExist());
    }

    // ---------------------------------------------------------------- galerie

    @Test
    void galerieAvecLegendesEtImagesProtegees() throws Exception {
        ResultActions ajout = ajouterPhoto(formateur, "  Remise des certificats  ")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.legende").value("Remise des certificats"))
                .andExpect(jsonPath("$.type").value("JPG"))
                .andExpect(jsonPath("$.ajouteePar.id").value(formateur.getId()));
        Long photo = id(ajout);
        assertThat(ajout.andReturn().getResponse().getHeader(HttpHeaders.LOCATION))
                .isEqualTo("/groupes/" + groupe.getId() + "/photos/" + photo);

        ajouterPhoto(formateur, "x".repeat(151))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("La légende ne doit pas dépasser 150 caractères."));
        ajouterPhoto(formateur, "x".repeat(150)).andExpect(status().isCreated());

        mockMvc.perform(patch("/groupes/{id}/photos/{p}", groupe.getId(), photo).with(connecte(formateur))
                .contentType(MediaType.APPLICATION_JSON).content("{\"legende\":\"Promotion 2026\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.legende").value("Promotion 2026"));
        mockMvc.perform(patch("/groupes/{id}/photos/{p}", groupe.getId(), photo).with(connecte(formateur))
                .contentType(MediaType.APPLICATION_JSON).content("{\"legende\":\"" + "y".repeat(151) + "\"}"))
                .andExpect(status().isBadRequest());

        String url = "/groupes/" + groupe.getId() + "/photos/" + photo + "/image";
        mockMvc.perform(get("/groupes/{id}/photos", groupe.getId()).with(connecte(membre)))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[?(@.id == " + photo + ")].url").value(url));

        String etag = mockMvc.perform(get(url).with(connecte(membre)))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_JPEG))
                .andExpect(content().bytes(JPG))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "max-age=86400, private"))
                .andReturn().getResponse().getHeader(HttpHeaders.ETAG);
        mockMvc.perform(get(url).with(connecte(membre)).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified());
        mockMvc.perform(get(url).with(connecte(exterieur))).andExpect(status().isNotFound());

        mockMvc.perform(get("/groupes/{id}", groupe.getId()).with(connecte(membre)))
                .andExpect(jsonPath("$.nombrePhotos").value(2));

        mockMvc.perform(delete("/groupes/{id}/photos/{p}", groupe.getId(), photo).with(connecte(membre)))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/groupes/{id}/photos/{p}", groupe.getId(), photo).with(connecte(formateur)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get(url).with(connecte(membre))).andExpect(status().isNotFound());
        mockMvc.perform(get("/groupes/{id}", groupe.getId()).with(connecte(membre)))
                .andExpect(jsonPath("$.nombrePhotos").value(1));
    }

    @Test
    void uneGalerieAccepteTrentePhotosAuPlus() throws Exception {
        for (int i = 0; i < 29; i++) {
            jdbc.update("""
                    INSERT INTO photo_groupe (groupe_id, nom_origine, type, taille, emplacement, date_ajout)
                    VALUES (?, 'p.jpg', 'JPG', 6, ?, now())
                    """, groupe.getId(), "test-" + groupe.getId() + "-" + i + ".jpg");
        }
        ajouterPhoto(formateur, null).andExpect(status().isCreated());
        ajouterPhoto(administrateur, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(
                        "La galerie a déjà 30 photos : supprimez-en une avant d'en ajouter une autre."));
    }

    @Test
    void unePhotoDUnAutreGroupeEstIntrouvable() throws Exception {
        Long photo = id(ajouterPhoto(formateur, null).andExpect(status().isCreated()));
        Groupe autre = groupeDepot.saveAndFlush(new Groupe(formation("Formation autre médias"), "Autre médias",
                null, LocalDateTime.now()));
        mockMvc.perform(get("/groupes/{id}/photos/{p}/image", autre.getId(), photo).with(connecte(administrateur)))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/groupes/{id}/photos/{p}", autre.getId(), photo).with(connecte(administrateur)))
                .andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------------- détail du groupe

    @Test
    void leDetailDonneLeNombreDeRessourcesDuClassroom() throws Exception {
        mockMvc.perform(get("/groupes/{id}", groupe.getId()).with(connecte(membre)))
                .andExpect(jsonPath("$.nombreRessources").value(0))
                .andExpect(jsonPath("$.nombrePhotos").value(0))
                .andExpect(jsonPath("$.banniere").doesNotExist())
                .andExpect(jsonPath("$.video").doesNotExist());

        Long module = id(mockMvc.perform(post("/groupes/{id}/classroom/modules", groupe.getId())
                .with(connecte(formateur)).contentType(MediaType.APPLICATION_JSON).content("{\"titre\":\"Angular\"}"))
                .andExpect(status().isCreated()));
        for (String titre : new String[] { "Doc", "Tutoriel" }) {
            mockMvc.perform(post("/classroom/modules/{id}/ressources", module).with(connecte(formateur))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"type\":\"LIEN\",\"titre\":\"" + titre + "\",\"url\":\"https://angular.dev\"}"))
                    .andExpect(status().isCreated());
        }

        mockMvc.perform(get("/groupes/{id}", groupe.getId()).with(connecte(membre)))
                .andExpect(jsonPath("$.nombreRessources").value(2));
    }
}
