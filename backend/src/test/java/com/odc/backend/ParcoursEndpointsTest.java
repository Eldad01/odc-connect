package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.AttestationDepot;
import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.ParcoursDepot;
import com.odc.backend.depot.PeriodeParcoursDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Attestation;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Parcours;
import com.odc.backend.entite.PeriodeParcours;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.StatutParcours;
import com.odc.backend.entite.StatutVerification;
import com.odc.backend.entite.TypeFichier;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.service.StockageAttestations;

/**
 * Tests d'integration des formations suivies du participant (US 10, tache 4)
 * sur une vraie base PostgreSQL. Les fichiers d'attestation vont dans un
 * dossier temporaire pour ne rien ecrire dans le depot.
 */
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Import(TestcontainersConfiguration.class)
@Transactional
class ParcoursEndpointsTest {

    private static final Path DOSSIER_ATTESTATIONS = creerDossierTemporaire();
    private static final byte[] CONTENU_PDF = "%PDF-1.7\n% attestation de test\n"
            .getBytes(StandardCharsets.ISO_8859_1);
    private static final byte[] SIGNATURE_PNG = { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A };

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UtilisateurDepot utilisateurDepot;
    @Autowired
    private FormationDepot formationDepot;
    @Autowired
    private ParcoursDepot parcoursDepot;
    @Autowired
    private PeriodeParcoursDepot periodeParcoursDepot;
    @Autowired
    private AttestationDepot attestationDepot;

    @DynamicPropertySource
    static void dossierAttestations(DynamicPropertyRegistry registre) {
        registre.add("app.attestations.dossier", DOSSIER_ATTESTATIONS::toString);
    }

    // ---------- Declaration ----------

    @Test
    void declarerUneNouvelleFormationCreeUnParcoursEtUnePeriodeEnAttente() throws Exception {
        Utilisateur awa = participant("awa@exemple.com");
        Formation web = formation("Développement web");

        mockMvc.perform(multipart("/moi/parcours")
                .file(fichierPdf("mon attestation.pdf", CONTENU_PDF))
                .param("formationId", web.getId().toString())
                .param("dateDebut", "2025-01-06")
                .param("dateFin", "2025-06-30")
                .param("statut", "TERMINEE")
                .param("certificatObtenu", "true")
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", startsWith("/moi/periodes/")))
                .andExpect(jsonPath("$.dateDebut").value("2025-01-06"))
                .andExpect(jsonPath("$.dateFin").value("2025-06-30"))
                .andExpect(jsonPath("$.statut").value("TERMINEE"))
                .andExpect(jsonPath("$.certificatObtenu").value(true))
                .andExpect(jsonPath("$.verification").value("EN_ATTENTE"));

        List<Parcours> parcours = parcoursDuParticipant(awa);
        assertThat(parcours).hasSize(1);
        Parcours cree = parcours.get(0);
        assertThat(cree.getFormation().getId()).isEqualTo(web.getId());
        assertThat(cree.getPeriodes()).hasSize(1);
        PeriodeParcours periode = cree.getPeriodes().get(0);
        assertThat(periode.getDateDebut()).isEqualTo(LocalDate.of(2025, 1, 6));
        assertThat(periode.getDateFin()).isEqualTo(LocalDate.of(2025, 6, 30));
        assertThat(periode.getStatut()).isEqualTo(StatutParcours.TERMINEE);
        assertThat(periode.isCertificatObtenu()).isTrue();
        assertThat(periode.getVerification()).isEqualTo(StatutVerification.EN_ATTENTE);
        assertThat(periode.getMotifRefus()).isNull();

        Attestation attestation = attestationDe(periode);
        assertThat(attestation.getNomOrigine()).isEqualTo("mon attestation.pdf");
        assertThat(attestation.getTypeFichier()).isEqualTo(TypeFichier.PDF);
        assertThat(attestation.getTaille()).isEqualTo(CONTENU_PDF.length);
        assertThat(attestation.getEmplacement()).doesNotContain("attestation").endsWith(".pdf");
        Path fichier = dossier().resolve(attestation.getEmplacement());
        assertThat(fichier).exists();
        assertThat(Files.readAllBytes(fichier)).isEqualTo(CONTENU_PDF);
    }

    @Test
    void declarerUneFormationDejaSuivieAjouteUneNouvellePeriodeAuParcoursExistant() throws Exception {
        Utilisateur awa = participant("awa@exemple.com");
        Formation web = formation("Développement web");
        enregistrerParcours(awa, web, StatutParcours.EN_COURS, null, null, StatutVerification.VALIDE, null);
        long attestationsAvant = attestationDepot.count();

        mockMvc.perform(multipart("/moi/parcours")
                .file(fichierPdf("seconde-session.pdf", CONTENU_PDF))
                .param("formationId", web.getId().toString())
                .param("dateDebut", "2024-01-08")
                .param("dateFin", "2024-06-28")
                .param("statut", "TERMINEE")
                .param("certificatObtenu", "true")
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.verification").value("EN_ATTENTE"));

        List<Parcours> parcours = parcoursDuParticipant(awa);
        assertThat(parcours).hasSize(1);
        assertThat(parcours.get(0).getPeriodes()).hasSize(2);
        PeriodeParcours nouvelle = parcours.get(0).getPeriodes().stream()
                .filter(p -> LocalDate.of(2024, 1, 8).equals(p.getDateDebut()))
                .findFirst().orElseThrow();
        assertThat(nouvelle.getStatut()).isEqualTo(StatutParcours.TERMINEE);
        assertThat(nouvelle.getVerification()).isEqualTo(StatutVerification.EN_ATTENTE);
        assertThat(attestationDepot.count()).isEqualTo(attestationsAvant + 1);
        assertThat(attestationDe(nouvelle).getNomOrigine()).isEqualTo("seconde-session.pdf");
    }

    @Test
    void declarerAvecUneImagePngEstAccepte() throws Exception {
        Utilisateur awa = participant("awa@exemple.com");
        Formation web = formation("Développement web");
        byte[] contenuPng = new byte[64];
        System.arraycopy(SIGNATURE_PNG, 0, contenuPng, 0, SIGNATURE_PNG.length);

        mockMvc.perform(multipart("/moi/parcours")
                .file(new MockMultipartFile("fichier", "attestation.png", "image/png", contenuPng))
                .param("formationId", web.getId().toString())
                .param("statut", "EN_COURS")
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.verification").value("EN_ATTENTE"));

        PeriodeParcours periode = parcoursDuParticipant(awa).get(0).getPeriodes().get(0);
        Attestation attestation = attestationDe(periode);
        assertThat(attestation.getTypeFichier()).isEqualTo(TypeFichier.PNG);
        assertThat(attestation.getEmplacement()).endsWith(".png");
        assertThat(dossier().resolve(attestation.getEmplacement())).exists();
    }

    @Test
    void declarerUneAttestationDeDixMoExactementEstAccepteeEtStockeeSurDisque() throws Exception {
        Utilisateur awa = participant("awa@exemple.com");
        Formation web = formation("Développement web");
        byte[] contenu = new byte[(int) StockageAttestations.TAILLE_MAX];
        System.arraycopy(CONTENU_PDF, 0, contenu, 0, CONTENU_PDF.length);

        mockMvc.perform(multipart("/moi/parcours")
                .file(fichierPdf("attestation-limite.pdf", contenu))
                .param("formationId", web.getId().toString())
                .param("statut", "TERMINEE")
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.verification").value("EN_ATTENTE"));

        PeriodeParcours periode = parcoursDuParticipant(awa).get(0).getPeriodes().get(0);
        Attestation attestation = attestationDe(periode);
        assertThat(attestation.getTypeFichier()).isEqualTo(TypeFichier.PDF);
        assertThat(attestation.getTaille()).isEqualTo(StockageAttestations.TAILLE_MAX);
        assertThat(attestation.getNomOrigine()).isEqualTo("attestation-limite.pdf");
        Path fichier = dossier().resolve(attestation.getEmplacement());
        assertThat(fichier).exists();
        assertThat(Files.size(fichier)).isEqualTo(StockageAttestations.TAILLE_MAX);
    }

    @Test
    void declarerAvecDesFormatsNonAutorisesMemesRenommesEnJpgOuPngRenvoie400SansRienEnregistrer()
            throws Exception {
        Utilisateur awa = participant("awa@exemple.com");
        Formation web = formation("Développement web");
        long fichiersAvant = fichiersDansDossier();

        byte[] gif = "GIF89a....".getBytes(StandardCharsets.ISO_8859_1);
        mockMvc.perform(multipart("/moi/parcours")
                .file(new MockMultipartFile("fichier", "photo.jpg", "image/jpeg", gif))
                .param("formationId", web.getId().toString())
                .param("statut", "EN_COURS")
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message")
                        .value("Le fichier doit être une attestation PDF, JPG ou PNG."));

        byte[] html = "<html><body>fausse attestation</body></html>"
                .getBytes(StandardCharsets.UTF_8);
        mockMvc.perform(multipart("/moi/parcours")
                .file(new MockMultipartFile("fichier", "capture.png", "image/png", html))
                .param("formationId", web.getId().toString())
                .param("statut", "EN_COURS")
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message")
                        .value("Le fichier doit être une attestation PDF, JPG ou PNG."));

        byte[] texte = "ceci n'est pas une image".getBytes(StandardCharsets.UTF_8);
        mockMvc.perform(multipart("/moi/parcours")
                .file(new MockMultipartFile("fichier", "photo.jpeg", "image/jpeg", texte))
                .param("formationId", web.getId().toString())
                .param("statut", "EN_COURS")
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Le fichier doit être une attestation PDF, JPG ou PNG."));

        assertThat(parcoursDuParticipant(awa)).isEmpty();
        assertThat(attestationDepot.count()).isZero();
        assertThat(fichiersDansDossier()).isEqualTo(fichiersAvant);
    }

    @Test
    void modifierAvecUnFichierTropGrosOuMauvaisFormatConserveLAncienneAttestation() throws Exception {
        Utilisateur awa = participant("awa@exemple.com");
        Formation web = formation("Développement web");
        Parcours parcours = enregistrerParcours(awa, web, StatutParcours.EN_COURS,
                LocalDate.of(2024, 1, 1), LocalDate.of(2024, 6, 30), StatutVerification.REFUSE,
                "Attestation illisible.");
        PeriodeParcours periode = parcours.getPeriodes().get(0);
        String emplacement = "ancienne-" + UUID.randomUUID() + ".pdf";
        Files.createDirectories(dossier());
        Files.write(dossier().resolve(emplacement), CONTENU_PDF);
        attestationDepot.saveAndFlush(new Attestation(periode, "ancienne.pdf", TypeFichier.PDF,
                CONTENU_PDF.length, emplacement));
        long fichiersAvant = fichiersDansDossier();

        byte[] tropGros = new byte[(int) StockageAttestations.TAILLE_MAX + 1];
        System.arraycopy(CONTENU_PDF, 0, tropGros, 0, CONTENU_PDF.length);
        mockMvc.perform(multipart(HttpMethod.PUT, "/moi/periodes/" + periode.getId())
                .file(fichierPdf("trop-gros.pdf", tropGros))
                .param("dateDebut", "2024-02-01")
                .param("dateFin", "2024-07-31")
                .param("statut", "TERMINEE")
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("Le fichier ne doit pas dépasser 10 Mo."));

        mockMvc.perform(multipart(HttpMethod.PUT, "/moi/periodes/" + periode.getId())
                .file(fichierPdf("faux.pdf", "ceci n'est pas un pdf".getBytes(StandardCharsets.UTF_8)))
                .param("dateDebut", "2024-02-01")
                .param("dateFin", "2024-07-31")
                .param("statut", "TERMINEE")
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message")
                        .value("Le fichier doit être une attestation PDF, JPG ou PNG."));

        PeriodeParcours intacte = periodeParcoursDepot.findById(periode.getId()).orElseThrow();
        assertThat(intacte.getStatut()).isEqualTo(StatutParcours.EN_COURS);
        assertThat(intacte.getDateDebut()).isEqualTo(LocalDate.of(2024, 1, 1));
        assertThat(intacte.getVerification()).isEqualTo(StatutVerification.REFUSE);
        assertThat(intacte.getMotifRefus()).isEqualTo("Attestation illisible.");
        Attestation ancienne = attestationDe(intacte);
        assertThat(ancienne.getNomOrigine()).isEqualTo("ancienne.pdf");
        assertThat(ancienne.getEmplacement()).isEqualTo(emplacement);
        assertThat(Files.readAllBytes(dossier().resolve(emplacement))).isEqualTo(CONTENU_PDF);
        assertThat(fichiersDansDossier()).isEqualTo(fichiersAvant);
    }

    @Test
    void declarerAvecDesDatesQuiChevauchentUnePeriodeExistanteRenvoie409SansRienEnregistrer() throws Exception {
        Utilisateur awa = participant("awa@exemple.com");
        Formation web = formation("Développement web");
        enregistrerParcours(awa, web, StatutParcours.TERMINEE, LocalDate.of(2024, 1, 1),
                LocalDate.of(2024, 6, 30), StatutVerification.VALIDE, null);
        long attestationsAvant = attestationDepot.count();
        long fichiersAvant = fichiersDansDossier();

        mockMvc.perform(multipart("/moi/parcours")
                .file(fichierPdf("attestation.pdf", CONTENU_PDF))
                .param("formationId", web.getId().toString())
                .param("dateDebut", "2024-06-15")
                .param("dateFin", "2024-12-31")
                .param("statut", "TERMINEE")
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message")
                        .value("Ces dates chevauchent une période existante pour cette formation."));

        assertThat(parcoursDuParticipant(awa).get(0).getPeriodes()).hasSize(1);
        assertThat(attestationDepot.count()).isEqualTo(attestationsAvant);
        assertThat(fichiersDansDossier()).isEqualTo(fichiersAvant);
    }

    @Test
    void declarerAvecUnMauvaisFormatOuUnFichierVideRenvoie400SansRienEnregistrer() throws Exception {
        Utilisateur awa = participant("awa@exemple.com");
        Formation web = formation("Développement web");
        long fichiersAvant = fichiersDansDossier();

        mockMvc.perform(multipart("/moi/parcours")
                .file(fichierPdf("faux.pdf", "ceci n'est pas un pdf".getBytes(StandardCharsets.UTF_8)))
                .param("formationId", web.getId().toString())
                .param("statut", "EN_COURS")
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message")
                        .value("Le fichier doit être une attestation PDF, JPG ou PNG."));

        mockMvc.perform(multipart("/moi/parcours")
                .file(new MockMultipartFile("fichier", "vide.pdf", "application/pdf", new byte[0]))
                .param("formationId", web.getId().toString())
                .param("statut", "EN_COURS")
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le fichier est vide."));

        assertThat(parcoursDuParticipant(awa)).isEmpty();
        assertThat(attestationDepot.count()).isZero();
        assertThat(fichiersDansDossier()).isEqualTo(fichiersAvant);
    }

    @Test
    void declarerAvecUnFichierDePlusDeDixMoRenvoie400SansRienEnregistrer() throws Exception {
        Utilisateur awa = participant("awa@exemple.com");
        Formation web = formation("Développement web");
        byte[] tropGros = new byte[10 * 1024 * 1024 + 1];
        System.arraycopy(CONTENU_PDF, 0, tropGros, 0, CONTENU_PDF.length);
        long fichiersAvant = fichiersDansDossier();

        mockMvc.perform(multipart("/moi/parcours")
                .file(new MockMultipartFile("fichier", "trop-gros.pdf", "application/pdf", tropGros))
                .param("formationId", web.getId().toString())
                .param("statut", "EN_COURS")
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("Le fichier ne doit pas dépasser 10 Mo."));

        assertThat(parcoursDuParticipant(awa)).isEmpty();
        assertThat(attestationDepot.count()).isZero();
        assertThat(fichiersDansDossier()).isEqualTo(fichiersAvant);
    }

    @Test
    void declarerSansFichierSansChampObligatoireOuAvecDatesIncoherentesRenvoie400() throws Exception {
        Utilisateur awa = participant("awa@exemple.com");
        Formation web = formation("Développement web");
        long fichiersAvant = fichiersDansDossier();

        mockMvc.perform(multipart("/moi/parcours")
                .param("formationId", web.getId().toString())
                .param("statut", "EN_COURS")
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le fichier est obligatoire."));

        mockMvc.perform(multipart("/moi/parcours")
                .file(fichierPdf("attestation.pdf", CONTENU_PDF))
                .param("statut", "EN_COURS")
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le paramètre « formationId » est obligatoire."));

        mockMvc.perform(multipart("/moi/parcours")
                .file(fichierPdf("attestation.pdf", CONTENU_PDF))
                .param("formationId", web.getId().toString())
                .param("statut", "INCONNU")
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le paramètre « statut » a une valeur invalide."));

        mockMvc.perform(multipart("/moi/parcours")
                .file(fichierPdf("attestation.pdf", CONTENU_PDF))
                .param("formationId", web.getId().toString())
                .param("dateDebut", "2025-06-30")
                .param("dateFin", "2025-01-06")
                .param("statut", "TERMINEE")
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("La date de fin ne peut pas précéder la date de début."));

        mockMvc.perform(post("/moi/parcours")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value(415));

        assertThat(parcoursDuParticipant(awa)).isEmpty();
        assertThat(fichiersDansDossier()).isEqualTo(fichiersAvant);
    }

    @Test
    void declarerAvecUnParticipantConnecteInconnuEnBaseRenvoie404() throws Exception {
        Formation web = formation("Développement web");

        mockMvc.perform(multipart("/moi/parcours")
                .file(fichierPdf("attestation.pdf", CONTENU_PDF))
                .param("formationId", web.getId().toString())
                .param("statut", "EN_COURS")
                .with(participantConnecte("inconnu@exemple.com")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Participant connecté introuvable."));
    }

    @Test
    void declarerSansUtilisateurConnecteRenvoie401SansRienEnregistrer() throws Exception {
        Formation web = formation("Développement web");
        long fichiersAvant = fichiersDansDossier();

        mockMvc.perform(multipart("/moi/parcours")
                .file(fichierPdf("attestation.pdf", CONTENU_PDF))
                .param("formationId", web.getId().toString())
                .param("statut", "EN_COURS"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));

        assertThat(fichiersDansDossier()).isEqualTo(fichiersAvant);
    }

    @Test
    void unAdministrateurNAPasAccesAuxFormationsSuiviesEtRecoit403() throws Exception {
        utilisateurDepot.saveAndFlush(new Utilisateur("Admin", "Chef", "admin@odc.bf", Role.ADMIN,
                StatutCompte.ACTIF));
        Formation web = formation("Développement web");
        long fichiersAvant = fichiersDansDossier();

        mockMvc.perform(get("/moi/parcours").with(ConnexionSimulee.admin("admin@odc.bf")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
        mockMvc.perform(multipart("/moi/parcours")
                .file(fichierPdf("attestation.pdf", CONTENU_PDF))
                .param("formationId", web.getId().toString())
                .param("statut", "EN_COURS")
                .with(ConnexionSimulee.admin("admin@odc.bf")))
                .andExpect(status().isForbidden());

        assertThat(fichiersDansDossier()).isEqualTo(fichiersAvant);
    }

    // ---------- Liste ----------

    @Test
    void listerMesParcoursRenvoyeSesFormationsEtPeriodesSansCellesDesAutres() throws Exception {
        Utilisateur awa = participant("awa@exemple.com");
        Utilisateur autre = participant("autre@exemple.com");
        Formation data = formation("Data analyst");
        Formation web = formation("Développement web");
        Formation design = formation("Design graphique");
        enregistrerParcours(awa, data, StatutParcours.TERMINEE, LocalDate.of(2024, 1, 8),
                LocalDate.of(2024, 6, 28), StatutVerification.VALIDE, null);
        enregistrerParcours(awa, web, StatutParcours.EN_COURS, LocalDate.of(2025, 1, 6),
                null, StatutVerification.REFUSE, "Attestation illisible.");
        enregistrerParcours(autre, design, StatutParcours.EN_COURS, null, null,
                StatutVerification.EN_ATTENTE, null);

        mockMvc.perform(get("/moi/parcours").with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.content[0].formation.intitule").value("Data analyst"))
                .andExpect(jsonPath("$.content[0].periodes[0].dateDebut").value("2024-01-08"))
                .andExpect(jsonPath("$.content[0].periodes[0].dateFin").value("2024-06-28"))
                .andExpect(jsonPath("$.content[0].periodes[0].statut").value("TERMINEE"))
                .andExpect(jsonPath("$.content[0].periodes[0].certificatObtenu").value(false))
                .andExpect(jsonPath("$.content[0].periodes[0].verification").value("VALIDE"))
                .andExpect(jsonPath("$.content[1].formation.intitule").value("Développement web"))
                .andExpect(jsonPath("$.content[1].periodes[0].statut").value("EN_COURS"))
                .andExpect(jsonPath("$.content[1].periodes[0].verification").value("REFUSE"))
                .andExpect(jsonPath("$.content[1].periodes[0].motifRefus").value("Attestation illisible."));

        mockMvc.perform(get("/moi/parcours").param("size", "500")
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(100))
                .andExpect(jsonPath("$.content.length()").value(2));

        mockMvc.perform(get("/moi/parcours").with(participantConnecte("autre@exemple.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].formation.intitule").value("Design graphique"));
    }

    // ---------- Modification et suppression ----------

    @Test
    void modifierUnePeriodeRefuseeLaRemetEnAttenteEtRemplaceLAttestation() throws Exception {
        Utilisateur awa = participant("awa@exemple.com");
        Formation web = formation("Développement web");
        Parcours parcours = enregistrerParcours(awa, web, StatutParcours.EN_COURS,
                LocalDate.of(2024, 1, 1), LocalDate.of(2024, 6, 30), StatutVerification.REFUSE,
                "Attestation illisible.");
        PeriodeParcours periode = parcours.getPeriodes().get(0);
        String ancienEmplacement = "ancienne-" + UUID.randomUUID() + ".pdf";
        Files.createDirectories(dossier());
        Files.write(dossier().resolve(ancienEmplacement), CONTENU_PDF);
        attestationDepot.saveAndFlush(new Attestation(periode, "ancienne.pdf", TypeFichier.PDF,
                100L, ancienEmplacement));

        mockMvc.perform(multipart(HttpMethod.PUT, "/moi/periodes/" + periode.getId())
                .file(fichierPdf("nouvelle.pdf", CONTENU_PDF))
                .param("dateDebut", "2024-02-01")
                .param("dateFin", "2024-07-31")
                .param("statut", "TERMINEE")
                .param("certificatObtenu", "true")
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(periode.getId()))
                .andExpect(jsonPath("$.dateDebut").value("2024-02-01"))
                .andExpect(jsonPath("$.dateFin").value("2024-07-31"))
                .andExpect(jsonPath("$.statut").value("TERMINEE"))
                .andExpect(jsonPath("$.certificatObtenu").value(true))
                .andExpect(jsonPath("$.verification").value("EN_ATTENTE"));

        PeriodeParcours modifiee = periodeParcoursDepot.findById(periode.getId()).orElseThrow();
        assertThat(modifiee.getVerification()).isEqualTo(StatutVerification.EN_ATTENTE);
        assertThat(modifiee.getMotifRefus()).isNull();
        assertThat(modifiee.getDateDebut()).isEqualTo(LocalDate.of(2024, 2, 1));
        assertThat(modifiee.getDateFin()).isEqualTo(LocalDate.of(2024, 7, 31));
        assertThat(modifiee.getStatut()).isEqualTo(StatutParcours.TERMINEE);
        assertThat(modifiee.isCertificatObtenu()).isTrue();

        Attestation nouvelle = attestationDe(modifiee);
        assertThat(nouvelle.getNomOrigine()).isEqualTo("nouvelle.pdf");
        assertThat(nouvelle.getEmplacement()).isNotEqualTo(ancienEmplacement).endsWith(".pdf");
        assertThat(Files.readAllBytes(dossier().resolve(nouvelle.getEmplacement()))).isEqualTo(CONTENU_PDF);
        assertThat(attestationDepot.count()).isEqualTo(1);
    }

    @Test
    void modifierOuSupprimerLaPeriodeDUnAutreParticipantRenvoie404() throws Exception {
        Utilisateur awa = participant("awa@exemple.com");
        Utilisateur autre = participant("autre@exemple.com");
        Formation web = formation("Développement web");
        Parcours parcoursAutre = enregistrerParcours(autre, web, StatutParcours.EN_COURS,
                LocalDate.of(2024, 1, 1), LocalDate.of(2024, 6, 30), StatutVerification.EN_ATTENTE, null);
        PeriodeParcours periode = parcoursAutre.getPeriodes().get(0);
        String emplacement = "autre-" + UUID.randomUUID() + ".pdf";
        Files.createDirectories(dossier());
        Files.write(dossier().resolve(emplacement), CONTENU_PDF);
        attestationDepot.saveAndFlush(new Attestation(periode, "autre.pdf", TypeFichier.PDF,
                CONTENU_PDF.length, emplacement));

        mockMvc.perform(multipart(HttpMethod.PUT, "/moi/periodes/" + periode.getId())
                .file(fichierPdf("intrus.pdf", CONTENU_PDF))
                .param("statut", "TERMINEE")
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Période introuvable."));

        mockMvc.perform(delete("/moi/periodes/" + periode.getId())
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Période introuvable."));

        PeriodeParcours intacte = periodeParcoursDepot.findById(periode.getId()).orElseThrow();
        assertThat(intacte.getVerification()).isEqualTo(StatutVerification.EN_ATTENTE);
        assertThat(attestationDe(intacte).getEmplacement()).isEqualTo(emplacement);
        assertThat(dossier().resolve(emplacement)).exists();
    }

    @Test
    void modifierOuSupprimerUnePeriodeValideRenvoie409() throws Exception {
        Utilisateur awa = participant("awa@exemple.com");
        Formation web = formation("Développement web");
        Parcours parcours = enregistrerParcours(awa, web, StatutParcours.TERMINEE,
                LocalDate.of(2024, 1, 1), LocalDate.of(2024, 6, 30), StatutVerification.VALIDE, null);
        PeriodeParcours periode = parcours.getPeriodes().get(0);
        String emplacement = "valide-" + UUID.randomUUID() + ".pdf";
        Files.createDirectories(dossier());
        Files.write(dossier().resolve(emplacement), CONTENU_PDF);
        attestationDepot.saveAndFlush(new Attestation(periode, "valide.pdf", TypeFichier.PDF,
                CONTENU_PDF.length, emplacement));

        mockMvc.perform(multipart(HttpMethod.PUT, "/moi/periodes/" + periode.getId())
                .file(fichierPdf("nouveau.pdf", CONTENU_PDF))
                .param("statut", "ABANDONNEE")
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message").value("Une période validée ne peut pas être modifiée."));

        mockMvc.perform(delete("/moi/periodes/" + periode.getId())
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Une période validée ne peut pas être supprimée."));

        PeriodeParcours intacte = periodeParcoursDepot.findById(periode.getId()).orElseThrow();
        assertThat(intacte.getStatut()).isEqualTo(StatutParcours.TERMINEE);
        assertThat(intacte.getVerification()).isEqualTo(StatutVerification.VALIDE);
        assertThat(attestationDe(intacte).getEmplacement()).isEqualTo(emplacement);
        assertThat(dossier().resolve(emplacement)).exists();
    }

    @Test
    void supprimerLaDernierePeriodeSupprimeLeParcoursEtLAttestation() throws Exception {
        Utilisateur awa = participant("awa@exemple.com");
        Formation web = formation("Développement web");
        Parcours parcours = enregistrerParcours(awa, web, StatutParcours.EN_COURS,
                LocalDate.of(2024, 1, 1), LocalDate.of(2024, 6, 30), StatutVerification.REFUSE,
                "Attestation illisible.");
        PeriodeParcours periode = parcours.getPeriodes().get(0);
        String emplacement = "a-supprimer-" + UUID.randomUUID() + ".pdf";
        Files.createDirectories(dossier());
        Files.write(dossier().resolve(emplacement), CONTENU_PDF);
        attestationDepot.saveAndFlush(new Attestation(periode, "a-supprimer.pdf", TypeFichier.PDF,
                CONTENU_PDF.length, emplacement));
        Long parcoursId = parcours.getId();
        Long periodeId = periode.getId();

        mockMvc.perform(delete("/moi/periodes/" + periodeId)
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isNoContent());

        assertThat(periodeParcoursDepot.findById(periodeId)).isEmpty();
        assertThat(attestationDepot.findByPeriodeId(periodeId)).isEmpty();
        assertThat(parcoursDepot.findById(parcoursId)).isEmpty();
        assertThat(parcoursDuParticipant(awa)).isEmpty();
    }

    @Test
    void supprimerUnePeriodeParmiDEuxConserveLeParcours() throws Exception {
        Utilisateur awa = participant("awa@exemple.com");
        Formation web = formation("Développement web");
        Parcours parcours = new Parcours(awa, web);
        parcours.ajouterPeriode(StatutParcours.EN_COURS, null, null, false).valider();
        PeriodeParcours aSupprimer = parcours.ajouterPeriode(StatutParcours.TERMINEE,
                LocalDate.of(2024, 1, 8), LocalDate.of(2024, 6, 28), false);
        parcours = parcoursDepot.saveAndFlush(parcours);
        aSupprimer = parcours.getPeriodes().stream()
                .filter(p -> p.getStatut() == StatutParcours.TERMINEE)
                .findFirst().orElseThrow();
        String emplacement = "partiel-" + UUID.randomUUID() + ".pdf";
        Files.createDirectories(dossier());
        Files.write(dossier().resolve(emplacement), CONTENU_PDF);
        attestationDepot.saveAndFlush(new Attestation(aSupprimer, "partiel.pdf", TypeFichier.PDF,
                CONTENU_PDF.length, emplacement));

        mockMvc.perform(delete("/moi/periodes/" + aSupprimer.getId())
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isNoContent());

        Parcours restant = parcoursDepot.findById(parcours.getId()).orElseThrow();
        assertThat(restant.getPeriodes()).hasSize(1);
        assertThat(restant.getPeriodes().get(0).getVerification()).isEqualTo(StatutVerification.VALIDE);
        assertThat(attestationDepot.findByPeriodeId(aSupprimer.getId())).isEmpty();
    }

    @Test
    void modifierSansNouveauFichierGardeLAttestationEtUneDateQuiChevaucheRenvoie409() throws Exception {
        Utilisateur awa = participant("awa@exemple.com");
        Formation web = formation("Développement web");
        Parcours parcours = new Parcours(awa, web);
        parcours.ajouterPeriode(StatutParcours.TERMINEE, LocalDate.of(2024, 1, 1),
                LocalDate.of(2024, 6, 30), false).valider();
        PeriodeParcours modifiable = parcours.ajouterPeriode(StatutParcours.TERMINEE,
                LocalDate.of(2024, 7, 1), LocalDate.of(2024, 12, 31), false);
        parcours = parcoursDepot.saveAndFlush(parcours);
        modifiable = parcours.getPeriodes().stream()
                .filter(p -> LocalDate.of(2024, 7, 1).equals(p.getDateDebut()))
                .findFirst().orElseThrow();
        String emplacement = "modifiable-" + UUID.randomUUID() + ".pdf";
        Files.createDirectories(dossier());
        Files.write(dossier().resolve(emplacement), CONTENU_PDF);
        attestationDepot.saveAndFlush(new Attestation(modifiable, "modifiable.pdf", TypeFichier.PDF,
                CONTENU_PDF.length, emplacement));

        mockMvc.perform(multipart(HttpMethod.PUT, "/moi/periodes/" + modifiable.getId())
                .param("dateDebut", "2024-06-15")
                .param("dateFin", "2024-12-31")
                .param("statut", "TERMINEE")
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("Ces dates chevauchent une période existante pour cette formation."));

        mockMvc.perform(multipart(HttpMethod.PUT, "/moi/periodes/" + modifiable.getId())
                .param("dateDebut", "2025-01-06")
                .param("dateFin", "2025-06-30")
                .param("statut", "EN_COURS")
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verification").value("EN_ATTENTE"));

        PeriodeParcours modifiee = periodeParcoursDepot.findById(modifiable.getId()).orElseThrow();
        assertThat(modifiee.getDateDebut()).isEqualTo(LocalDate.of(2025, 1, 6));
        assertThat(attestationDe(modifiee).getEmplacement()).isEqualTo(emplacement);
        assertThat(dossier().resolve(emplacement)).exists();
    }

    // ---------- Outils ----------

    private static Path creerDossierTemporaire() {
        try {
            return Files.createTempDirectory("odc-attestations-test-");
        } catch (IOException e) {
            throw new IllegalStateException("Impossible de creer le dossier temporaire des attestations", e);
        }
    }

    private static Path dossier() {
        return DOSSIER_ATTESTATIONS;
    }

    private static long fichiersDansDossier() throws IOException {
        if (!Files.exists(DOSSIER_ATTESTATIONS)) {
            return 0;
        }
        try (Stream<Path> fichiers = Files.list(DOSSIER_ATTESTATIONS)) {
            return fichiers.count();
        }
    }

    private MockMultipartFile fichierPdf(String nom, byte[] contenu) {
        return new MockMultipartFile("fichier", nom, "application/pdf", contenu);
    }

    private static RequestPostProcessor participantConnecte(String email) {
        return ConnexionSimulee.participant(email);
    }

    private Utilisateur participant(String email) {
        return utilisateurDepot.saveAndFlush(
                new Utilisateur("Kaboré", "Awa", email, Role.PARTICIPANT, StatutCompte.ACTIF));
    }

    private Formation formation(String intitule) {
        return formationDepot.saveAndFlush(new Formation(intitule));
    }

    private Parcours enregistrerParcours(Utilisateur participant, Formation formation, StatutParcours statut,
            LocalDate dateDebut, LocalDate dateFin, StatutVerification verification, String motif) {
        Parcours parcours = new Parcours(participant, formation);
        PeriodeParcours periode = parcours.ajouterPeriode(statut, dateDebut, dateFin, false);
        if (verification == StatutVerification.VALIDE) {
            periode.valider();
        } else if (verification == StatutVerification.REFUSE) {
            periode.refuser(motif);
        }
        return parcoursDepot.saveAndFlush(parcours);
    }

    private Attestation attestationDe(PeriodeParcours periode) {
        return attestationDepot.findByPeriodeId(periode.getId()).orElseThrow();
    }

    private List<Parcours> parcoursDuParticipant(Utilisateur participant) {
        return parcoursDepot.findAll().stream()
                .filter(p -> p.getParticipant().getId().equals(participant.getId()))
                .toList();
    }
}
