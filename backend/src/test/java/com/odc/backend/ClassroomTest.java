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

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.ResultActions;

import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.MembreGroupeDepot;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.MembreGroupe;
import com.odc.backend.entite.RoleGroupe;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.service.RessourceAjoutee;

/**
 * Classroom (V13) : accès par groupe, progression et pourcentage, états des
 * modules, prochaine ressource, droits de gestion, PDF et suppressions.
 */
@RecordApplicationEvents
class ClassroomTest extends BaseMessagerieTest {

    private static final Path DOSSIER = creerDossierTemporaire();
    private static final byte[] PDF = "%PDF-1.7\n% cours\n".getBytes(StandardCharsets.US_ASCII);

    @Autowired
    private GroupeDepot groupeDepot;
    @Autowired
    private MembreGroupeDepot membreDepot;
    @Autowired
    private ApplicationEvents evenementsPublies;

    @DynamicPropertySource
    static void dossierClassroom(DynamicPropertyRegistry registre) {
        registre.add("app.classroom.dossier", DOSSIER::toString);
    }

    private static Path creerDossierTemporaire() {
        try {
            return Files.createTempDirectory("odc-classroom-test");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // ------------------------------------------------------------ outils

    private Groupe groupe(String intitule) {
        return groupeDepot.saveAndFlush(new Groupe(formation("Formation " + intitule), intitule, null,
                LocalDateTime.now()));
    }

    private void membre(Groupe groupe, Utilisateur utilisateur, RoleGroupe role) {
        membreDepot.saveAndFlush(new MembreGroupe(groupe, utilisateur, role, LocalDateTime.now()));
    }

    private static Long id(ResultActions resultat) throws Exception {
        String reponse = resultat.andReturn().getResponse().getContentAsString();
        return Long.valueOf(reponse.replaceAll("^\\{\"id\":(\\d+).*$", "$1"));
    }

    private Long module(Utilisateur qui, Groupe groupe, String titre) throws Exception {
        return id(mockMvc.perform(post("/groupes/{id}/classroom/modules", groupe.getId()).with(connecte(qui))
                .contentType(MediaType.APPLICATION_JSON).content("{\"titre\":\"" + titre + "\"}"))
                .andExpect(status().isCreated()));
    }

    private ResultActions lien(Utilisateur qui, Long moduleId, String type, String titre, String url) throws Exception {
        return mockMvc.perform(post("/classroom/modules/{id}/ressources", moduleId).with(connecte(qui))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"" + type + "\",\"titre\":\"" + titre + "\",\"url\":" + (url == null ? "null"
                        : "\"" + url + "\"") + ",\"dureeMinutes\":12,\"pages\":4}"));
    }

    private Long video(Utilisateur qui, Long moduleId, String titre) throws Exception {
        return id(lien(qui, moduleId, "VIDEO", titre, "https://youtube.com/watch?v=" + titre)
                .andExpect(status().isCreated()));
    }

    private ResultActions pdf(Utilisateur qui, Long moduleId, byte[] contenu) throws Exception {
        return mockMvc.perform(multipart("/classroom/modules/{id}/ressources", moduleId)
                .file(new MockMultipartFile("ressource", "", MediaType.APPLICATION_JSON_VALUE,
                        "{\"type\":\"PDF\",\"titre\":\"Support\",\"pages\":12}".getBytes(StandardCharsets.UTF_8)))
                .file(new MockMultipartFile("pdf", "support.pdf", MediaType.APPLICATION_PDF_VALUE, contenu))
                .with(connecte(qui)));
    }

    // --------------------------------------------------------------- accès

    @Test
    void seulsLesMembresEtLAdminVoientLeClassroom() throws Exception {
        Groupe groupe = groupe("Full Stack CL");
        Utilisateur administrateur = admin("Admin");
        Utilisateur awa = participant("Awa");
        Utilisateur intrus = participant("Intrus");
        membre(groupe, awa, RoleGroupe.MEMBRE);

        mockMvc.perform(get("/groupes/{id}/classroom", groupe.getId()).with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parcours").value((Object) null))
                .andExpect(jsonPath("$.modules.length()").value(0))
                .andExpect(jsonPath("$.progression.pourcentage").value(0));
        Long ressource = video(administrateur, module(administrateur, groupe, "Bases"), "intro");

        mockMvc.perform(get("/groupes/{id}/classroom", groupe.getId()).with(connecte(intrus)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/ressources/{id}", ressource).with(connecte(intrus)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Ressource introuvable."));
        mockMvc.perform(put("/ressources/{id}/terminee", ressource).with(connecte(intrus)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/groupes/{id}/classroom", groupe.getId()).with(connecte(administrateur)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parcours.titre").value("Full Stack CL"));
    }

    // ------------------------------------------------- progression et états

    @Test
    void laProgressionLesEtatsEtLaProchaineRessourceSuiventLOrdre() throws Exception {
        Groupe groupe = groupe("Full Stack CL");
        Utilisateur formateur = participant("Formateur");
        Utilisateur awa = participant("Awa");
        membre(groupe, formateur, RoleGroupe.FORMATEUR_REFERENT);
        membre(groupe, awa, RoleGroupe.MEMBRE);
        Long m1 = module(formateur, groupe, "Module 1");
        Long m2 = module(formateur, groupe, "Module 2");
        Long m3 = module(formateur, groupe, "Module 3");
        module(formateur, groupe, "Module vide");
        Long r1 = video(formateur, m1, "r1");
        Long r2 = video(formateur, m1, "r2");
        Long r3 = video(formateur, m2, "r3");
        video(formateur, m2, "r4");
        video(formateur, m3, "r5");
        assertThat(evenementsPublies.stream(RessourceAjoutee.class)).hasSize(5);

        mockMvc.perform(put("/ressources/{id}/terminee", r1).with(connecte(awa)))
                .andExpect(jsonPath("$.terminees").value(1))
                .andExpect(jsonPath("$.total").value(5))
                .andExpect(jsonPath("$.pourcentage").value(20));
        // Sans doublon
        mockMvc.perform(put("/ressources/{id}/terminee", r1).with(connecte(awa)))
                .andExpect(jsonPath("$.terminees").value(1));
        mockMvc.perform(put("/ressources/{id}/terminee", r2).with(connecte(awa)));
        mockMvc.perform(put("/ressources/{id}/terminee", r3).with(connecte(awa)));

        mockMvc.perform(get("/groupes/{id}/classroom", groupe.getId()).with(connecte(awa)))
                .andExpect(jsonPath("$.progression.terminees").value(3))
                .andExpect(jsonPath("$.progression.pourcentage").value(60))
                .andExpect(jsonPath("$.modules[0].etat").value("TERMINE"))
                .andExpect(jsonPath("$.modules[1].etat").value("EN_COURS"))
                .andExpect(jsonPath("$.modules[1].terminees").value(1))
                .andExpect(jsonPath("$.modules[2].etat").value("A_VENIR"))
                .andExpect(jsonPath("$.modules[3].etat").value("A_VENIR"))
                .andExpect(jsonPath("$.modules[1].ressources[0].etat").value("TERMINE"))
                .andExpect(jsonPath("$.modules[1].ressources[1].etat").value("A_VOIR"))
                .andExpect(jsonPath("$.prochaineRessource.titre").value("r4"));

        // Annulation : r1 redevient à voir, le module 1 redevient EN_COURS
        mockMvc.perform(delete("/ressources/{id}/terminee", r1).with(connecte(awa)))
                .andExpect(jsonPath("$.terminees").value(2));
        mockMvc.perform(get("/groupes/{id}/classroom", groupe.getId()).with(connecte(awa)))
                .andExpect(jsonPath("$.modules[0].etat").value("EN_COURS"))
                .andExpect(jsonPath("$.modules[1].etat").value("A_VENIR"))
                .andExpect(jsonPath("$.prochaineRessource.id").value(r1));
    }

    @Test
    void leDetailDonneLesRessourcesLieesLaSuivanteEtLeFormateurReferent() throws Exception {
        Groupe groupe = groupe("Full Stack CL");
        Utilisateur referent = utilisateur("Paul", "Kaboré", com.odc.backend.entite.Role.PARTICIPANT,
                com.odc.backend.entite.StatutCompte.ACTIF);
        Utilisateur awa = participant("Awa");
        membre(groupe, referent, RoleGroupe.FORMATEUR_REFERENT);
        membre(groupe, awa, RoleGroupe.MEMBRE);
        Long m1 = module(referent, groupe, "Module 1");
        Long m2 = module(referent, groupe, "Module 2");
        Long r1 = video(referent, m1, "r1");
        Long r2 = video(referent, m1, "r2");
        Long r3 = video(referent, m2, "r3");

        mockMvc.perform(get("/ressources/{id}", r2).with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.moduleTitre").value("Module 1"))
                .andExpect(jsonPath("$.url").value("https://youtube.com/watch?v=r2"))
                .andExpect(jsonPath("$.dureeMinutes").value(12))
                .andExpect(jsonPath("$.pages").value((Object) null))
                .andExpect(jsonPath("$.etat").value("A_VOIR"))
                .andExpect(jsonPath("$.ressourcesLiees.length()").value(1))
                .andExpect(jsonPath("$.ressourcesLiees[0].id").value(r1))
                .andExpect(jsonPath("$.ressourceSuivante.id").value(r3))
                .andExpect(jsonPath("$.formateurReferent.nom").value("Kaboré"))
                .andExpect(jsonPath("$.formateurReferent.email").doesNotExist());
        mockMvc.perform(get("/groupes/{id}/classroom/recentes", groupe.getId()).with(connecte(awa)))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(r3));
        mockMvc.perform(get("/groupes/{id}/classroom/recentes", groupe.getId()).param("limite", "11")
                .with(connecte(awa)))
                .andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------- gestion

    @Test
    void seulsLAdminEtLesFormateursGerentLeClassroom() throws Exception {
        Groupe groupe = groupe("Full Stack CL");
        Utilisateur formateur = participant("Formateur");
        Utilisateur intervenant = participant("Intervenant");
        Utilisateur awa = participant("Awa");
        membre(groupe, formateur, RoleGroupe.FORMATEUR);
        membre(groupe, intervenant, RoleGroupe.INTERVENANT);
        membre(groupe, awa, RoleGroupe.MEMBRE);

        mockMvc.perform(put("/groupes/{id}/classroom", groupe.getId()).with(connecte(formateur))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"titre\":\"Parcours Full Stack\",\"description\":\"De zéro à la mise en production\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parcours.titre").value("Parcours Full Stack"));
        Long m1 = module(formateur, groupe, "Module 1");
        for (Utilisateur refuse : new Utilisateur[] { intervenant, awa }) {
            mockMvc.perform(post("/groupes/{id}/classroom/modules", groupe.getId()).with(connecte(refuse))
                    .contentType(MediaType.APPLICATION_JSON).content("{\"titre\":\"Pirate\"}"))
                    .andExpect(status().isForbidden());
            lien(refuse, m1, "LIEN", "Pirate", "https://exemple.com").andExpect(status().isForbidden());
            mockMvc.perform(delete("/classroom/modules/{id}", m1).with(connecte(refuse)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(delete("/groupes/{id}/classroom", groupe.getId()).with(connecte(refuse)))
                    .andExpect(status().isForbidden());
        }
        lien(admin("Admin"), m1, "LIEN", "Doc officielle", "https://angular.dev").andExpect(status().isCreated());
    }

    @Test
    void lesRessourcesSontControlees() throws Exception {
        Groupe groupe = groupe("Full Stack CL");
        Utilisateur administrateur = admin("Admin");
        Long m1 = module(administrateur, groupe, "Module 1");

        lien(administrateur, m1, "VIDEO", "Sans adresse", null).andExpect(status().isBadRequest());
        lien(administrateur, m1, "LIEN", "En http", "http://exemple.com")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("L'adresse doit être un lien https valide."));
        lien(administrateur, m1, "PDF", "Sans fichier", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le fichier PDF est obligatoire pour une ressource PDF."));
        pdf(administrateur, m1, "pas un pdf".getBytes(StandardCharsets.UTF_8))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le fichier de la ressource doit être un PDF."));
        pdf(administrateur, m1, Arrays.copyOf(PDF, 10 * 1024 * 1024 + 1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le PDF ne doit pas dépasser 10 Mo."));
        // Le lien d'une vidéo garde sa durée ; un lien ne garde ni durée ni pages
        lien(administrateur, m1, "LIEN", "Doc", "https://angular.dev")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.dureeMinutes").value((Object) null))
                .andExpect(jsonPath("$.pages").value((Object) null));
    }

    @Test
    void lePdfEstServiProtegeAvecCacheEtEtag() throws Exception {
        Groupe groupe = groupe("Full Stack CL");
        Utilisateur administrateur = admin("Admin");
        Utilisateur awa = participant("Awa");
        membre(groupe, awa, RoleGroupe.MEMBRE);
        Long ressource = id(pdf(administrateur, module(administrateur, groupe, "Module 1"), PDF)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.pdfUrl").exists())
                .andExpect(jsonPath("$.pages").value(12)));

        String etag = mockMvc.perform(get("/ressources/{id}/pdf", ressource).with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(content().bytes(PDF))
                .andExpect(header().string("Cache-Control", "max-age=86400, private"))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.startsWith("inline")))
                .andReturn().getResponse().getHeader("ETag");
        mockMvc.perform(get("/ressources/{id}/pdf", ressource).header("If-None-Match", etag).with(connecte(awa)))
                .andExpect(status().isNotModified());
        mockMvc.perform(get("/ressources/{id}/pdf", ressource).with(connecte(participant("Intrus"))))
                .andExpect(status().isNotFound());
    }

    @Test
    void lesModulesEtRessourcesSeReordonnent() throws Exception {
        Groupe groupe = groupe("Full Stack CL");
        Utilisateur administrateur = admin("Admin");
        Long m1 = module(administrateur, groupe, "Un");
        Long m2 = module(administrateur, groupe, "Deux");
        Long r1 = video(administrateur, m1, "a");
        Long r2 = video(administrateur, m1, "b");

        mockMvc.perform(put("/groupes/{id}/classroom/modules/ordre", groupe.getId()).with(connecte(administrateur))
                .contentType(MediaType.APPLICATION_JSON).content("{\"ids\":[" + m2 + "," + m1 + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.modules[0].titre").value("Deux"));
        mockMvc.perform(put("/groupes/{id}/classroom/modules/ordre", groupe.getId()).with(connecte(administrateur))
                .contentType(MediaType.APPLICATION_JSON).content("{\"ids\":[" + m2 + "]}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/classroom/modules/{id}/ressources/ordre", m1).with(connecte(administrateur))
                .contentType(MediaType.APPLICATION_JSON).content("{\"ids\":[" + r2 + "," + r1 + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.modules[1].ressources[0].titre").value("b"));
        mockMvc.perform(put("/classroom/modules/{id}", m1).with(connecte(administrateur))
                .contentType(MediaType.APPLICATION_JSON).content("{\"titre\":\"Premier\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.titre").value("Premier"));
    }

    // ---------------------------------------------------------- suppressions

    @Test
    void lesSuppressionsEnleventRessourcesEtProgression() throws Exception {
        Groupe groupe = groupe("Full Stack CL");
        Utilisateur administrateur = admin("Admin");
        Utilisateur awa = participant("Awa");
        membre(groupe, awa, RoleGroupe.MEMBRE);
        Long m1 = module(administrateur, groupe, "Module 1");
        Long m2 = module(administrateur, groupe, "Module 2");
        Long r1 = video(administrateur, m1, "r1");
        Long r2 = video(administrateur, m2, "r2");
        mockMvc.perform(put("/ressources/{id}/terminee", r1).with(connecte(awa)));
        mockMvc.perform(put("/ressources/{id}/terminee", r2).with(connecte(awa)));

        mockMvc.perform(delete("/ressources/{id}", r1).with(connecte(administrateur)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/ressources/{id}", r1).with(connecte(awa))).andExpect(status().isNotFound());
        mockMvc.perform(delete("/classroom/modules/{id}", m2).with(connecte(administrateur)))
                .andExpect(status().isNoContent());
        synchroniser();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM ressource_terminee", Long.class)).isZero();

        // Un groupe (sans membre) qui a un parcours ne peut pas être supprimé : il faut d'abord supprimer le parcours
        membreDepot.deleteAll();
        mockMvc.perform(delete("/groupes/{id}", groupe.getId()).with(connecte(administrateur)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("Impossible de supprimer ce groupe : supprimez d'abord son parcours Classroom."));
        mockMvc.perform(delete("/groupes/{id}/classroom", groupe.getId()).with(connecte(administrateur)))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/groupes/{id}/classroom", groupe.getId()).with(connecte(administrateur)))
                .andExpect(status().isNotFound());
        synchroniser();
        for (String table : new String[] { "parcours_groupe", "module_classroom", "ressource" }) {
            assertThat(jdbc.queryForObject("SELECT count(*) FROM " + table, Long.class)).as(table).isZero();
        }
        mockMvc.perform(delete("/groupes/{id}", groupe.getId()).with(connecte(administrateur)))
                .andExpect(status().isNoContent());
    }
}
