package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.ResultActions;

import com.odc.backend.depot.OffreDepot;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Offre;
import com.odc.backend.entite.StatutOffre;
import com.odc.backend.entite.TypeOffre;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.service.ServiceMaintenance;

/**
 * Offres conformes au prototype (V9) : nouveaux champs, PDF de l'offre, moyen de
 * candidature obligatoire, filtre par type et date de clôture.
 */
class OffresPrototypeTest extends BaseMessagerieTest {

    private static final Path DOSSIER_OFFRES = creerDossierTemporaire();
    private static final byte[] CONTENU_PDF = "%PDF-1.7\n% offre de test\n".getBytes(StandardCharsets.US_ASCII);

    @Autowired
    private OffreDepot offreDepot;
    @Autowired
    private ServiceMaintenance serviceMaintenance;

    @DynamicPropertySource
    static void dossierOffres(DynamicPropertyRegistry registre) {
        registre.add("app.offres.dossier", DOSSIER_OFFRES::toString);
    }

    private static Path creerDossierTemporaire() {
        try {
            return Files.createTempDirectory("odc-offres-test");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // ------------------------------------------------------------ outils

    private static String offreJson(Long formationId, String type, String moyens) {
        return """
                {"titre":"Développeur Angular","organisation":"Orange","typeContrat":"%s",
                 "description":"Rejoindre l'équipe web","competencesRequises":"Angular",
                 "formationsIds":[%d]%s}
                """.formatted(type, formationId, moyens.isEmpty() ? "" : "," + moyens);
    }

    private ResultActions creer(Utilisateur qui, String json) throws Exception {
        return mockMvc.perform(post("/offres").with(connecte(qui))
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions creerAvecPdf(Utilisateur qui, String json, MockMultipartFile pdf) throws Exception {
        var requete = multipart("/offres")
                .file(new MockMultipartFile("offre", "", MediaType.APPLICATION_JSON_VALUE,
                        json.getBytes(StandardCharsets.UTF_8)));
        if (pdf != null) {
            requete.file(pdf);
        }
        return mockMvc.perform(requete.with(connecte(qui)));
    }

    private static MockMultipartFile pdf(String partie, byte[] contenu) {
        return new MockMultipartFile(partie, "fiche-de-poste.pdf", MediaType.APPLICATION_PDF_VALUE, contenu);
    }

    private static Long id(ResultActions resultat) throws Exception {
        String json = resultat.andReturn().getResponse().getContentAsString();
        return Long.valueOf(json.replaceAll("^\\{\"id\":(\\d+).*$", "$1"));
    }

    private static long nombreDeFichiers() throws IOException {
        try (Stream<Path> fichiers = Files.list(DOSSIER_OFFRES)) {
            return fichiers.count();
        }
    }

    private Offre offreEnBase(Formation formation, Utilisateur auteur, TypeOffre type, String contact) {
        Offre offre = new Offre("Offre " + type, "Orange", type, "Description", "Java", contact, auteur);
        offre.getFormations().add(formation);
        return offreDepot.saveAndFlush(offre);
    }

    // ------------------------------------------------------ création

    @Test
    void creeUneOffreAvecLesChampsDuPrototype() throws Exception {
        Formation web = formation("Développement web OP");
        Utilisateur administrateur = admin("Admin");

        Long id = id(creer(administrateur, offreJson(web.getId(), "EMPLOI", """
                "lieu":" Dakar ","duree":"6 mois","contrat":"CDI",
                "missions":[" Développer les écrans ","","Écrire les tests"],
                "lienSite":"https://exemple.com/postuler","emailContact":"rh@exemple.com"
                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lieu").value("Dakar"))
                .andExpect(jsonPath("$.duree").value("6 mois"))
                .andExpect(jsonPath("$.contrat").value("CDI"))
                .andExpect(jsonPath("$.missions.length()").value(2))
                .andExpect(jsonPath("$.missions[0]").value("Développer les écrans"))
                .andExpect(jsonPath("$.missions[1]").value("Écrire les tests"))
                .andExpect(jsonPath("$.lienSite").value("https://exemple.com/postuler"))
                .andExpect(jsonPath("$.emailContact").value("rh@exemple.com"))
                .andExpect(jsonPath("$.contactCandidature").value("rh@exemple.com"))
                .andExpect(jsonPath("$.pdfDisponible").value(false))
                .andExpect(jsonPath("$.dateCloture").value((Object) null)));

        mockMvc.perform(get("/offres").with(connecte(participant("Awa"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.id == " + id + ")].lieu").value("Dakar"))
                .andExpect(jsonPath("$.content[?(@.id == " + id + ")].missions[1]").value("Écrire les tests"))
                .andExpect(jsonPath("$.content[?(@.id == " + id + ")].pdfDisponible").value(false));
        assertThat(offreDepot.findById(id).orElseThrow().getContactCandidature()).isNull();
    }

    @Test
    void lAncienContactEstRangeDansLeLienOuLEmail() throws Exception {
        Formation web = formation("Développement web OP");
        Utilisateur administrateur = admin("Admin");

        creer(administrateur, offreJson(web.getId(), "STAGE", "\"contactCandidature\":\"https://exemple.com/stage\""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lienSite").value("https://exemple.com/stage"))
                .andExpect(jsonPath("$.emailContact").value((Object) null))
                .andExpect(jsonPath("$.contactCandidature").value("https://exemple.com/stage"));
        creer(administrateur, offreJson(web.getId(), "STAGE", "\"contactCandidature\":\"stage@exemple.com\""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.emailContact").value("stage@exemple.com"));
    }

    @Test
    void refuseUnLienQuiNEstPasEnHttps() throws Exception {
        Formation web = formation("Développement web OP");
        Utilisateur administrateur = admin("Admin");

        creer(administrateur, offreJson(web.getId(), "STAGE", "\"lienSite\":\"http://exemple.com/postuler\""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le lien du site doit être une adresse https valide."));
        creer(administrateur, offreJson(web.getId(), "STAGE", "\"contactCandidature\":\"http://exemple.com\""))
                .andExpect(status().isBadRequest());
        creer(administrateur, offreJson(web.getId(), "STAGE", "\"emailContact\":\"pas-un-email\""))
                .andExpect(status().isBadRequest());
    }

    @Test
    void refuseUneOffreSansAucunMoyenDeCandidater() throws Exception {
        Formation web = formation("Développement web OP");

        creer(admin("Admin"), offreJson(web.getId(), "STAGE", ""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Un moyen de candidature est obligatoire : un PDF, un lien (https) ou un e-mail."));
    }

    // ------------------------------------------------------------ PDF

    @Test
    void creeUneOffreAvecSeulementUnPdfPuisLeTelecharge() throws Exception {
        Formation web = formation("Développement web OP");
        Utilisateur administrateur = admin("Admin");

        Long id = id(creerAvecPdf(administrateur, offreJson(web.getId(), "FORMATION", ""), pdf("pdf", CONTENU_PDF))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.pdfDisponible").value(true))
                .andExpect(jsonPath("$.lienSite").value((Object) null))
                .andExpect(jsonPath("$.emailContact").value((Object) null)));

        mockMvc.perform(get("/offres/{id}/pdf", id).with(connecte(participant("Awa"))))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string("Content-Disposition",
                        org.hamcrest.Matchers.containsString("fiche-de-poste.pdf")))
                .andExpect(content().bytes(CONTENU_PDF));
    }

    @Test
    void unPdfRefuseEmpecheLaCreationDeLOffre() throws Exception {
        Formation web = formation("Développement web OP");
        Utilisateur administrateur = admin("Admin");
        long offresAvant = offreDepot.count();
        long fichiersAvant = nombreDeFichiers();

        creerAvecPdf(administrateur, offreJson(web.getId(), "STAGE", ""),
                pdf("pdf", "Ceci n'est pas un PDF".getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le fichier de l'offre doit être un PDF."));
        byte[] tropLourd = Arrays.copyOf(CONTENU_PDF, 10 * 1024 * 1024 + 1);
        creerAvecPdf(administrateur, offreJson(web.getId(), "STAGE", "\"emailContact\":\"rh@exemple.com\""),
                pdf("pdf", tropLourd))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le PDF ne doit pas dépasser 10 Mo."));

        assertThat(offreDepot.count()).isEqualTo(offresAvant);
        assertThat(nombreDeFichiers()).isEqualTo(fichiersAvant);
    }

    @Test
    void lAdministrateurAjouteRemplaceEtSupprimeLePdf() throws Exception {
        Formation web = formation("Développement web OP");
        Utilisateur administrateur = admin("Admin");
        Offre offre = offreEnBase(web, administrateur, TypeOffre.STAGE, "rh@exemple.com");
        long fichiersAvant = nombreDeFichiers();

        mockMvc.perform(multipart("/offres/{id}/pdf", offre.getId()).file(pdf("fichier", CONTENU_PDF))
                .with(connecte(administrateur)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pdfDisponible").value(true));
        mockMvc.perform(multipart("/offres/{id}/pdf", offre.getId()).file(pdf("fichier", "pas un pdf".getBytes()))
                .with(connecte(administrateur)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(delete("/offres/{id}/pdf", offre.getId()).with(connecte(administrateur)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/offres/{id}", offre.getId()).with(connecte(administrateur)))
                .andExpect(jsonPath("$.pdfDisponible").value(false));
        mockMvc.perform(get("/offres/{id}/pdf", offre.getId()).with(connecte(administrateur)))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/offres/{id}/pdf", offre.getId()).with(connecte(administrateur)))
                .andExpect(status().isNotFound());
        // Le test est annulé à la fin : le fichier, lui, n'est effacé qu'après validation
        assertThat(nombreDeFichiers()).isGreaterThanOrEqualTo(fichiersAvant);
    }

    @Test
    void seulLAdministrateurEnvoieOuSupprimeUnPdf() throws Exception {
        Formation web = formation("Développement web OP");
        Utilisateur administrateur = admin("Admin");
        Utilisateur awa = participant("Awa");
        Offre offre = offreEnBase(web, administrateur, TypeOffre.STAGE, "rh@exemple.com");

        mockMvc.perform(multipart("/offres/{id}/pdf", offre.getId()).file(pdf("fichier", CONTENU_PDF))
                .with(connecte(awa)))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/offres/{id}/pdf", offre.getId()).with(connecte(awa)))
                .andExpect(status().isForbidden());
        creerAvecPdf(awa, offreJson(web.getId(), "STAGE", ""), pdf("pdf", CONTENU_PDF))
                .andExpect(status().isForbidden());
    }

    @Test
    void leDernierMoyenDeCandidatureNePeutPasEtreRetire() throws Exception {
        Formation web = formation("Développement web OP");
        Utilisateur administrateur = admin("Admin");
        Long avecPdfSeulement = id(creerAvecPdf(administrateur, offreJson(web.getId(), "STAGE", ""),
                pdf("pdf", CONTENU_PDF)));
        Offre avecEmail = offreEnBase(web, administrateur, TypeOffre.STAGE, "rh@exemple.com");

        // PDF seul : il ne peut pas être supprimé
        mockMvc.perform(delete("/offres/{id}/pdf", avecPdfSeulement).with(connecte(administrateur)))
                .andExpect(status().isConflict());
        // E-mail seul, sans PDF : le vider est refusé
        mockMvc.perform(patch("/offres/{id}", avecEmail.getId()).with(connecte(administrateur))
                .contentType(MediaType.APPLICATION_JSON).content("{\"emailContact\":\"\"}"))
                .andExpect(status().isBadRequest());
        // PDF présent : vider le lien et l'e-mail est permis
        mockMvc.perform(patch("/offres/{id}", avecPdfSeulement).with(connecte(administrateur))
                .contentType(MediaType.APPLICATION_JSON).content("{\"lienSite\":\"\",\"lieu\":\"En ligne\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lieu").value("En ligne"));
        // Après l'ajout d'un lien, le PDF peut être supprimé
        mockMvc.perform(patch("/offres/{id}", avecPdfSeulement).with(connecte(administrateur))
                .contentType(MediaType.APPLICATION_JSON).content("{\"lienSite\":\"https://exemple.com\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/offres/{id}/pdf", avecPdfSeulement).with(connecte(administrateur)))
                .andExpect(status().isNoContent());
    }

    // ------------------------------------------------- filtre et clôture

    @Test
    void filtreLaListeParTypeEtParFormation() throws Exception {
        Formation web = formation("Développement web OP");
        Formation data = formation("Data OP");
        Utilisateur administrateur = admin("Admin");
        Offre stage = offreEnBase(web, administrateur, TypeOffre.STAGE, "rh@exemple.com");
        Offre emploiWeb = offreEnBase(web, administrateur, TypeOffre.EMPLOI, "rh@exemple.com");
        Offre emploiData = offreEnBase(data, administrateur, TypeOffre.EMPLOI, "rh@exemple.com");
        Utilisateur awa = participant("Awa");

        mockMvc.perform(get("/offres").param("type", "EMPLOI").with(connecte(awa)))
                .andExpect(jsonPath("$.content[?(@.id == " + emploiWeb.getId() + ")]").isNotEmpty())
                .andExpect(jsonPath("$.content[?(@.id == " + emploiData.getId() + ")]").isNotEmpty())
                .andExpect(jsonPath("$.content[?(@.id == " + stage.getId() + ")]").isEmpty())
                .andExpect(jsonPath("$.content[?(@.typeContrat != 'EMPLOI')]").isEmpty());
        mockMvc.perform(get("/offres").param("type", "EMPLOI").param("formation", web.getId().toString())
                .param("size", "6").with(connecte(awa)))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.size").value(6))
                .andExpect(jsonPath("$.content[0].id").value(emploiWeb.getId()));
        mockMvc.perform(get("/offres").param("type", "STAGIAIRE").with(connecte(awa)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void laClotureManuelleEnregistreSaDate() throws Exception {
        Formation web = formation("Développement web OP");
        Utilisateur administrateur = admin("Admin");
        Offre offre = offreEnBase(web, administrateur, TypeOffre.STAGE, "rh@exemple.com");
        LocalDateTime avant = LocalDateTime.now().minusSeconds(1);

        mockMvc.perform(patch("/offres/{id}/cloture", offre.getId()).with(connecte(administrateur)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("CLOTUREE"))
                .andExpect(jsonPath("$.dateCloture").exists());
        synchroniser();
        assertThat(offreDepot.findById(offre.getId()).orElseThrow().getDateCloture()).isAfter(avant);
    }

    @Test
    void lExpirationEnregistreLaDateLimiteCommeDateDeCloture() {
        Formation web = formation("Développement web OP");
        Offre offre = offreEnBase(web, admin("Admin"), TypeOffre.STAGE, "rh@exemple.com");
        LocalDateTime dateLimite = LocalDateTime.of(2026, 1, 15, 18, 0);
        offre.setDateLimite(dateLimite);
        offreDepot.saveAndFlush(offre);

        serviceMaintenance.expirerOffres(LocalDateTime.now());

        Offre expiree = offreDepot.findById(offre.getId()).orElseThrow();
        assertThat(expiree.getStatut()).isEqualTo(StatutOffre.EXPIREE);
        assertThat(expiree.getDateCloture()).isEqualTo(dateLimite);
    }
}
