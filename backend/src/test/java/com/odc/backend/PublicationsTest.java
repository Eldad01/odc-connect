package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.ResultActions;

import com.odc.backend.depot.CategoriePublicationDepot;
import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.MembreGroupeDepot;
import com.odc.backend.depot.PublicationDepot;
import com.odc.backend.entite.CategoriePublication;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.MembreGroupe;
import com.odc.backend.entite.Publication;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.RoleGroupe;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.service.PublicationCreee;

/**
 * Fil de la communauté, étape A (V11) : visibilité par groupe, droits de
 * publication et de suppression, pièces jointes, image en cache, j'aime et
 * signets sans doublon, compteurs, contributions et catégories.
 */
@RecordApplicationEvents
class PublicationsTest extends BaseMessagerieTest {

    private static final Path DOSSIER_IMAGES = creerDossierTemporaire();
    private static final byte[] PNG = { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13 };
    private static final byte[] WEBP = "RIFF\0\0\0\0WEBPVP8 ".getBytes(StandardCharsets.ISO_8859_1);

    @Autowired
    private PublicationDepot publicationDepot;
    @Autowired
    private CategoriePublicationDepot categorieDepot;
    @Autowired
    private GroupeDepot groupeDepot;
    @Autowired
    private MembreGroupeDepot membreDepot;
    @Autowired
    private ApplicationEvents evenementsPublies;

    @DynamicPropertySource
    static void dossierImages(DynamicPropertyRegistry registre) {
        registre.add("app.publications.dossier", DOSSIER_IMAGES::toString);
    }

    private static Path creerDossierTemporaire() {
        try {
            return Files.createTempDirectory("odc-publications-test");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // ------------------------------------------------------------ données

    private CategoriePublication categorie(String libelle) {
        return categorieDepot.findAllByOrderByOrdreAscIdAsc().stream()
                .filter(c -> c.getLibelle().equals(libelle)).findFirst().orElseThrow();
    }

    private Groupe groupe(String intitule) {
        return groupeDepot.saveAndFlush(new Groupe(formation("Formation " + intitule), intitule, null,
                LocalDateTime.now()));
    }

    private void membre(Groupe groupe, Utilisateur utilisateur, RoleGroupe role) {
        membreDepot.saveAndFlush(new MembreGroupe(groupe, utilisateur, role, LocalDateTime.now()));
    }

    private Publication publication(Utilisateur auteur, Groupe groupe, String texte) {
        Publication publication = new Publication(auteur, groupe, LocalDateTime.now());
        publication.setCategorie(categorie("Entraide"));
        publication.setTexte(texte);
        return publicationDepot.saveAndFlush(publication);
    }

    private static String json(Long categorieId, Long groupeId, String texte, String lien) {
        return """
                {"categorieId":%d,"groupeId":%s,"titre":"Titre","texte":"%s","lien":%s}
                """.formatted(categorieId, groupeId, texte, lien == null ? "null" : "\"" + lien + "\"");
    }

    private ResultActions publier(Utilisateur qui, String json) throws Exception {
        return mockMvc.perform(post("/publications").with(connecte(qui))
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions publierAvecImage(Utilisateur qui, String json, byte[] image) throws Exception {
        return mockMvc.perform(multipart("/publications")
                .file(new MockMultipartFile("publication", "", MediaType.APPLICATION_JSON_VALUE,
                        json.getBytes(StandardCharsets.UTF_8)))
                .file(new MockMultipartFile("image", "photo.png", "image/png", image))
                .with(connecte(qui)));
    }

    private static Long id(ResultActions resultat) throws Exception {
        String reponse = resultat.andReturn().getResponse().getContentAsString();
        return Long.valueOf(reponse.replaceAll("^\\{\"id\":(\\d+).*$", "$1"));
    }

    private static long nombreDImages() throws IOException {
        try (Stream<Path> fichiers = Files.list(DOSSIER_IMAGES)) {
            return fichiers.count();
        }
    }

    // ---------------------------------------------------------- visibilité

    @Test
    void leFilMontreMesGroupesEtLaCommunauteMaisPasLesAutresGroupes() throws Exception {
        Utilisateur administrateur = admin("Admin");
        Utilisateur awa = participant("Awa");
        Groupe sien = groupe("Full Stack PU");
        Groupe autre = groupe("Data PU");
        membre(sien, awa, RoleGroupe.MEMBRE);
        Publication communaute = publication(administrateur, null, "Bienvenue à tous");
        Publication deSonGroupe = publication(administrateur, sien, "Atelier jeudi");
        Publication dAutreGroupe = publication(administrateur, autre, "Secret du groupe Data");

        String fil = mockMvc.perform(get("/publications").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.id == " + communaute.getId() + ")].groupe").value((Object) null))
                .andExpect(jsonPath("$.content[?(@.id == " + deSonGroupe.getId() + ")].groupe.intitule")
                        .value("Full Stack PU"))
                .andExpect(jsonPath("$.content[?(@.id == " + dAutreGroupe.getId() + ")]").isEmpty())
                .andReturn().getResponse().getContentAsString();
        assertThat(fil).doesNotContain("@exemple.com");
        mockMvc.perform(get("/publications/{id}", dAutreGroupe.getId()).with(connecte(awa)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/publications").param("groupe", autre.getId().toString()).with(connecte(awa)))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/publications/{id}/reaction", dAutreGroupe.getId()).with(connecte(awa)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/publications/{id}", dAutreGroupe.getId()).with(connecte(administrateur)))
                .andExpect(status().isOk());
    }

    @Test
    void leFilDonneUnExtraitEtLeDetailLeTexteComplet() throws Exception {
        Utilisateur awa = participant("Awa");
        Publication longue = publication(admin("Admin"), null, "a".repeat(400));

        mockMvc.perform(get("/publications").with(connecte(awa)))
                .andExpect(jsonPath("$.content[0].texteTronque").value(true))
                .andExpect(jsonPath("$.content[0].texte").value("a".repeat(300)));
        mockMvc.perform(get("/publications/{id}", longue.getId()).with(connecte(awa)))
                .andExpect(jsonPath("$.texteTronque").value(false))
                .andExpect(jsonPath("$.texte").value("a".repeat(400)));
    }

    // ----------------------------------------------------------- publier

    @Test
    void unMembrePublieDansSonGroupeAvecSonRole() throws Exception {
        Utilisateur awa = participant("Awa");
        Groupe sien = groupe("Full Stack PU");
        membre(sien, awa, RoleGroupe.MODERATEUR);

        Long id = id(publier(awa, json(categorie("Entraide").getId(), sien.getId(), "Qui a un bon tuto ?",
                "https://exemple.com/tuto"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.auteur.prenom").value("Awa"))
                .andExpect(jsonPath("$.auteur.roleGroupe").value("MODERATEUR"))
                .andExpect(jsonPath("$.auteur.email").doesNotExist())
                .andExpect(jsonPath("$.categorie.libelle").value("Entraide"))
                .andExpect(jsonPath("$.lien").value("https://exemple.com/tuto"))
                .andExpect(jsonPath("$.image").value((Object) null))
                .andExpect(jsonPath("$.peutModifier").value(true))
                .andExpect(jsonPath("$.peutSupprimer").value(true)));
        assertThat(evenementsPublies.stream(PublicationCreee.class))
                .containsExactly(new PublicationCreee(id, awa.getId(), sien.getId()));
    }

    @Test
    void lesDroitsDePublicationSontControles() throws Exception {
        Utilisateur administrateur = admin("Admin");
        Utilisateur awa = participant("Awa");
        Groupe sien = groupe("Full Stack PU");
        Groupe autre = groupe("Data PU");
        membre(sien, awa, RoleGroupe.MEMBRE);
        Long entraide = categorie("Entraide").getId();
        Long annonces = categorie("Annonces ODC").getId();

        publier(awa, json(entraide, null, "Pour tous", null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Seul un administrateur peut publier pour toute la communauté."));
        publier(awa, json(entraide, autre.getId(), "Intrusion", null)).andExpect(status().isNotFound());
        publier(awa, json(annonces, sien.getId(), "Fausse annonce", null)).andExpect(status().isForbidden());
        // L'administrateur publie pour toute la communauté, et dans un groupe dont il n'est pas membre
        publier(administrateur, json(annonces, null, "Annonce officielle", null)).andExpect(status().isCreated());
        publier(administrateur, json(annonces, autre.getId(), "Annonce Data", null)).andExpect(status().isCreated());
    }

    @Test
    void lesChampsEtPiecesJointesSontControles() throws Exception {
        Utilisateur administrateur = admin("Admin");
        Long entraide = categorie("Entraide").getId();
        long publicationsAvant = publicationDepot.count();
        long imagesAvant = nombreDImages();

        publier(administrateur, json(entraide, null, " ", null)).andExpect(status().isBadRequest());
        publier(administrateur, json(entraide, null, "Texte", "http://exemple.com"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le lien doit être une adresse https valide."));
        publierAvecImage(administrateur, json(entraide, null, "Image et lien", "https://exemple.com"), PNG)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Une publication a une seule pièce jointe : une image, un lien, un sondage, une vidéo ou un fichier."));
        publierAvecImage(administrateur, json(entraide, null, "Pas une image", null),
                "%PDF-1.7".getBytes(StandardCharsets.US_ASCII))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("L'image doit être au format JPG, PNG ou WebP."));
        publierAvecImage(administrateur, json(entraide, null, "Trop lourde", null),
                Arrays.copyOf(PNG, 5 * 1024 * 1024 + 1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("L'image ne doit pas dépasser 5 Mo."));

        assertThat(publicationDepot.count()).isEqualTo(publicationsAvant);
        assertThat(nombreDImages()).isEqualTo(imagesAvant);
    }

    // -------------------------------------------------------------- image

    @Test
    void lImageEstServieAvecCacheEtEtagQuiChangeAvecLImage() throws Exception {
        Utilisateur administrateur = admin("Admin");
        Utilisateur awa = participant("Awa");
        Long entraide = categorie("Entraide").getId();
        Long id = id(publierAvecImage(administrateur, json(entraide, null, "Photo", null), PNG)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.image.type").value("PNG")));

        String etag = mockMvc.perform(get("/publications/{id}/image", id).with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(content().bytes(PNG))
                .andExpect(header().string("Cache-Control", "max-age=86400, private"))
                .andReturn().getResponse().getHeader("ETag");
        assertThat(etag).isNotBlank();
        mockMvc.perform(get("/publications/{id}/image", id).header("If-None-Match", etag).with(connecte(awa)))
                .andExpect(status().isNotModified());

        // Image remplacée par l'auteur (WebP) : nouvel ETag
        mockMvc.perform(multipart(HttpMethod.PUT, "/publications/{id}", id)
                .file(new MockMultipartFile("publication", "", MediaType.APPLICATION_JSON_VALUE,
                        json(entraide, null, "Nouvelle photo", null).getBytes(StandardCharsets.UTF_8)))
                .file(new MockMultipartFile("image", "photo.webp", "image/webp", WEBP))
                .with(connecte(administrateur)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.image.type").value("WEBP"));
        String nouvelEtag = mockMvc.perform(get("/publications/{id}/image", id).header("If-None-Match", etag)
                .with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/webp"))
                .andReturn().getResponse().getHeader("ETag");
        assertThat(nouvelEtag).isNotEqualTo(etag);

        // Image retirée
        mockMvc.perform(put("/publications/{id}", id).with(connecte(administrateur))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"categorieId\":" + entraide + ",\"texte\":\"Sans photo\",\"retirerImage\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.image").value((Object) null));
        mockMvc.perform(get("/publications/{id}/image", id).with(connecte(awa)))
                .andExpect(status().isNotFound());
    }

    // ----------------------------------------------------- j'aime et signets

    @Test
    void jaimeEtSignetSansDoublon() throws Exception {
        Utilisateur administrateur = admin("Admin");
        Utilisateur awa = participant("Awa");
        Publication publication = publication(administrateur, null, "À aimer");

        mockMvc.perform(put("/publications/{id}/reaction", publication.getId()).with(connecte(awa)))
                .andExpect(jsonPath("$.jaime").value(true))
                .andExpect(jsonPath("$.nombreJaime").value(1));
        mockMvc.perform(put("/publications/{id}/reaction", publication.getId()).with(connecte(awa)))
                .andExpect(jsonPath("$.nombreJaime").value(1));
        mockMvc.perform(get("/publications/{id}", publication.getId()).with(connecte(awa)))
                .andExpect(jsonPath("$.jaime").value(true))
                .andExpect(jsonPath("$.nombreJaime").value(1));
        mockMvc.perform(delete("/publications/{id}/reaction", publication.getId()).with(connecte(awa)))
                .andExpect(jsonPath("$.jaime").value(false))
                .andExpect(jsonPath("$.nombreJaime").value(0));

        mockMvc.perform(put("/publications/{id}/enregistrement", publication.getId()).with(connecte(awa)))
                .andExpect(status().isNoContent());
        mockMvc.perform(put("/publications/{id}/enregistrement", publication.getId()).with(connecte(awa)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/moi/publications-enregistrees").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].enregistree").value(true));
        // Ouvert aussi aux administrateurs
        mockMvc.perform(get("/moi/publications-enregistrees").with(connecte(administrateur)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(delete("/publications/{id}/enregistrement", publication.getId()).with(connecte(awa)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/moi/publications-enregistrees").with(connecte(awa)))
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    // --------------------------------------------- modification, suppression

    @Test
    void seulLAuteurModifieEtLeGroupeNeChangePas() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur moussa = participant("Moussa");
        Groupe sien = groupe("Full Stack PU");
        Groupe autre = groupe("Data PU");
        membre(sien, awa, RoleGroupe.MEMBRE);
        membre(sien, moussa, RoleGroupe.MEMBRE);
        membre(autre, awa, RoleGroupe.MEMBRE);
        Publication publication = publication(awa, sien, "Première version");
        Long entraide = categorie("Entraide").getId();

        mockMvc.perform(put("/publications/{id}", publication.getId()).with(connecte(moussa))
                .contentType(MediaType.APPLICATION_JSON).content(json(entraide, sien.getId(), "Pirate", null)))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/publications/{id}", publication.getId()).with(connecte(awa))
                .contentType(MediaType.APPLICATION_JSON).content(json(entraide, autre.getId(), "Corrigée", null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.texte").value("Corrigée"))
                .andExpect(jsonPath("$.groupe.intitule").value("Full Stack PU"))
                .andExpect(jsonPath("$.dateModification").exists());
    }

    @Test
    void lesDroitsDeSuppressionSuiventLeRoleDansLeGroupe() throws Exception {
        Utilisateur awa = participant("Awa");
        Groupe groupe = groupe("Full Stack PU");
        membre(groupe, awa, RoleGroupe.MEMBRE);
        Utilisateur membreSimple = participant("Simple");
        Utilisateur intervenant = participant("Intervenant");
        Utilisateur moderateur = participant("Moderateur");
        Utilisateur formateur = participant("Formateur");
        Utilisateur referent = participant("Referent");
        membre(groupe, membreSimple, RoleGroupe.MEMBRE);
        membre(groupe, intervenant, RoleGroupe.INTERVENANT);
        membre(groupe, moderateur, RoleGroupe.MODERATEUR);
        membre(groupe, formateur, RoleGroupe.FORMATEUR);
        membre(groupe, referent, RoleGroupe.FORMATEUR_REFERENT);

        Publication p1 = publication(awa, groupe, "1");
        mockMvc.perform(get("/publications/{id}", p1.getId()).with(connecte(membreSimple)))
                .andExpect(jsonPath("$.peutSupprimer").value(false));
        mockMvc.perform(delete("/publications/{id}", p1.getId()).with(connecte(membreSimple)))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/publications/{id}", p1.getId()).with(connecte(intervenant)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/publications/{id}", p1.getId()).with(connecte(moderateur)))
                .andExpect(jsonPath("$.peutSupprimer").value(true))
                .andExpect(jsonPath("$.peutModifier").value(false));
        mockMvc.perform(delete("/publications/{id}", p1.getId()).with(connecte(moderateur)))
                .andExpect(status().isNoContent());
        Publication p2 = publication(awa, groupe, "2");
        mockMvc.perform(delete("/publications/{id}", p2.getId()).with(connecte(formateur)))
                .andExpect(status().isNoContent());
        Publication p3 = publication(awa, groupe, "3");
        mockMvc.perform(delete("/publications/{id}", p3.getId()).with(connecte(referent)))
                .andExpect(status().isNoContent());
        Publication p4 = publication(awa, groupe, "4");
        mockMvc.perform(delete("/publications/{id}", p4.getId()).with(connecte(awa)))
                .andExpect(status().isNoContent());
        Publication p5 = publication(awa, groupe, "5");
        mockMvc.perform(delete("/publications/{id}", p5.getId()).with(connecte(admin("Admin"))))
                .andExpect(status().isNoContent());
        assertThat(publicationDepot.count()).isZero();
    }

    @Test
    void unGroupeQuiADesPublicationsNePeutPasEtreSupprime() throws Exception {
        Utilisateur administrateur = admin("Admin");
        Groupe groupe = groupe("Full Stack PU");
        publication(administrateur, groupe, "Bonjour");

        mockMvc.perform(delete("/groupes/{id}", groupe.getId()).with(connecte(administrateur)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("Impossible de supprimer ce groupe : des publications y sont rattachées."));
    }

    // ------------------------------------------- compteurs et contributions

    @Test
    void lesCompteursEtLesContributionsNeComptentQueLeVisible() throws Exception {
        Utilisateur administrateur = admin("Admin");
        Utilisateur awa = participant("Awa");
        Utilisateur paul = participant("Paul");
        Groupe sien = groupe("Full Stack PU");
        Groupe autre = groupe("Data PU");
        membre(sien, awa, RoleGroupe.MEMBRE);
        membre(sien, paul, RoleGroupe.MEMBRE);
        membre(autre, paul, RoleGroupe.MEMBRE);
        publication(paul, sien, "Visible 1");
        publication(paul, sien, "Visible 2");
        publication(paul, autre, "Invisible pour Awa");
        publication(administrateur, null, "Communauté");

        mockMvc.perform(get("/publications/compteurs").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.parCategorie[?(@.libelle == 'Entraide')].nombre").value(3))
                .andExpect(jsonPath("$.parCategorie[?(@.libelle == 'Victoires')].nombre").value(0));
        mockMvc.perform(get("/publications/compteurs").param("groupe", sien.getId().toString()).with(connecte(awa)))
                .andExpect(jsonPath("$.total").value(2));

        mockMvc.perform(get("/membres/{id}/contributions", paul.getId()).param("limite", "1").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value(2))
                .andExpect(jsonPath("$.dernieres.length()").value(1));
        mockMvc.perform(get("/membres/{id}/contributions", paul.getId()).with(connecte(administrateur)))
                .andExpect(jsonPath("$.nombre").value(3));
        Utilisateur suspendu = utilisateur("Rose", "Suspendue", Role.PARTICIPANT, StatutCompte.SUSPENDU_INACTIF);
        mockMvc.perform(get("/membres/{id}/contributions", suspendu.getId()).with(connecte(awa)))
                .andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------ catégories

    @Test
    void lAdministrateurGereLesCategories() throws Exception {
        Utilisateur administrateur = admin("Admin");
        Utilisateur awa = participant("Awa");

        mockMvc.perform(get("/publications/categories").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].libelle").value("Annonces ODC"))
                .andExpect(jsonPath("$[0].reserveeAdmin").value(true))
                .andExpect(jsonPath("$.length()").value(5));
        mockMvc.perform(post("/publications/categories").with(connecte(awa))
                .contentType(MediaType.APPLICATION_JSON).content("{\"libelle\":\"Pirate\"}"))
                .andExpect(status().isForbidden());

        Long id = id(mockMvc.perform(post("/publications/categories").with(connecte(administrateur))
                .contentType(MediaType.APPLICATION_JSON).content("{\"libelle\":\"Événements\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ordre").value(6)));
        mockMvc.perform(post("/publications/categories").with(connecte(administrateur))
                .contentType(MediaType.APPLICATION_JSON).content("{\"libelle\":\"entraide\"}"))
                .andExpect(status().isConflict());
        mockMvc.perform(put("/publications/categories/{id}", id).with(connecte(administrateur))
                .contentType(MediaType.APPLICATION_JSON).content("{\"libelle\":\"Agenda\",\"ordre\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.libelle").value("Agenda"))
                .andExpect(jsonPath("$.ordre").value(0));
        mockMvc.perform(delete("/publications/categories/{id}", id).with(connecte(administrateur)))
                .andExpect(status().isNoContent());

        publication(administrateur, null, "Utilise Entraide");
        mockMvc.perform(delete("/publications/categories/{id}", categorie("Entraide").getId())
                .with(connecte(administrateur)))
                .andExpect(status().isConflict());
    }
}
