package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.AttestationDepot;
import com.odc.backend.depot.DepotStatistiques;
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
import com.odc.backend.service.ServiceEmail;

/**
 * Tests d'integration de la verification des formations suivies (US 10, tache
 * 5) sur une vraie base PostgreSQL : liste des periodes a verifier, validation
 * et refus avec e-mail, telechargement protege de l'attestation et RG 14. Les
 * fichiers d'attestation vont dans un dossier temporaire.
 */
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Import(TestcontainersConfiguration.class)
@Transactional
class VerificationPeriodesEndpointsTest {

    /** Message commun de GestionnaireErreurs quand @PreAuthorize refuse le rôle. */
    private static final String MESSAGE_ROLE_REFUSE =
            "Accès refusé : vous n'avez pas le droit d'effectuer cette action.";

    private static final Path DOSSIER_ATTESTATIONS = creerDossierTemporaire();
    private static final byte[] CONTENU_PDF = "%PDF-1.7\n% attestation de test\n"
            .getBytes(StandardCharsets.ISO_8859_1);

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
    @Autowired
    private DepotStatistiques depotStatistiques;

    @MockitoBean
    private ServiceEmail serviceEmail;

    private int compteurDeclaration;

    @DynamicPropertySource
    static void dossierAttestations(DynamicPropertyRegistry registre) {
        registre.add("app.attestations.dossier", DOSSIER_ATTESTATIONS::toString);
    }

    // ---------- Liste des periodes a verifier ----------

    @Test
    void adminListeLesPeriodesEnAttenteAvecNouveauParcoursEtNouvellePeriode() throws Exception {
        admin();
        Utilisateur awa = participant("awa@exemple.com");
        Utilisateur autre = participant("autre@exemple.com");
        Formation web = formation("Développement web");
        Formation data = formation("Data analyst");

        Parcours parcoursAwa = new Parcours(awa, web);
        PeriodeParcours dejaValidee = ajouterPeriode(parcoursAwa, StatutParcours.TERMINEE,
                LocalDate.of(2024, 1, 8), LocalDate.of(2024, 6, 28), StatutVerification.VALIDE, null);
        PeriodeParcours nouvellePeriode = ajouterPeriode(parcoursAwa, StatutParcours.TERMINEE,
                LocalDate.of(2025, 1, 6), LocalDate.of(2025, 6, 30), StatutVerification.EN_ATTENTE, null);
        parcoursDepot.saveAndFlush(parcoursAwa);

        Parcours parcoursAutre = new Parcours(autre, data);
        PeriodeParcours premierParcours = ajouterPeriode(parcoursAutre, StatutParcours.EN_COURS,
                null, null, StatutVerification.EN_ATTENTE, null);
        parcoursDepot.saveAndFlush(parcoursAutre);

        Parcours parcoursRefuse = new Parcours(autre, formation("Design graphique"));
        ajouterPeriode(parcoursRefuse, StatutParcours.EN_COURS, null, null,
                StatutVerification.REFUSE, "Attestation illisible.");
        parcoursDepot.saveAndFlush(parcoursRefuse);

        mockMvc.perform(get("/periodes").param("verification", "EN_ATTENTE")
                .with(ConnexionSimulee.admin("admin@odc.bf")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.content[0].id").value(nouvellePeriode.getId()))
                .andExpect(jsonPath("$.content[0].parcoursId").value(parcoursAwa.getId()))
                .andExpect(jsonPath("$.content[0].formation.intitule").value("Développement web"))
                .andExpect(jsonPath("$.content[0].participant.email").value("awa@exemple.com"))
                .andExpect(jsonPath("$.content[0].dateDebut").value("2025-01-06"))
                .andExpect(jsonPath("$.content[0].dateFin").value("2025-06-30"))
                .andExpect(jsonPath("$.content[0].statut").value("TERMINEE"))
                .andExpect(jsonPath("$.content[0].verification").value("EN_ATTENTE"))
                .andExpect(jsonPath("$.content[0].nouveauParcours").value(false))
                .andExpect(jsonPath("$.content[0].periodesValidees.length()").value(1))
                .andExpect(jsonPath("$.content[0].periodesValidees[0].id").value(dejaValidee.getId()))
                .andExpect(jsonPath("$.content[0].periodesValidees[0].dateDebut").value("2024-01-08"))
                .andExpect(jsonPath("$.content[0].periodesValidees[0].verification").value("VALIDE"))
                .andExpect(jsonPath("$.content[1].id").value(premierParcours.getId()))
                .andExpect(jsonPath("$.content[1].formation.intitule").value("Data analyst"))
                .andExpect(jsonPath("$.content[1].participant.email").value("autre@exemple.com"))
                .andExpect(jsonPath("$.content[1].nouveauParcours").value(true))
                .andExpect(jsonPath("$.content[1].periodesValidees.length()").value(0));

        mockMvc.perform(get("/periodes").param("verification", "EN_ATTENTE")
                .param("size", "1").param("page", "1")
                .with(ConnexionSimulee.admin("admin@odc.bf")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(premierParcours.getId()));

        mockMvc.perform(get("/periodes").param("verification", "EN_ATTENTE")
                .param("size", "500").with(ConnexionSimulee.admin("admin@odc.bf")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(100))
                .andExpect(jsonPath("$.content.length()").value(2));
    }

    @Test
    void adminListeSansFiltrePuisFiltreParStatutDeVerification() throws Exception {
        admin();
        Utilisateur awa = participant("awa@exemple.com");
        Formation web = formation("Développement web");
        Parcours parcours = new Parcours(awa, web);
        PeriodeParcours validee = ajouterPeriode(parcours, StatutParcours.TERMINEE,
                LocalDate.of(2024, 1, 8), LocalDate.of(2024, 6, 28), StatutVerification.VALIDE, null);
        PeriodeParcours refusee = ajouterPeriode(parcours, StatutParcours.TERMINEE,
                LocalDate.of(2025, 1, 6), LocalDate.of(2025, 6, 30), StatutVerification.REFUSE,
                "Attestation illisible.");
        PeriodeParcours enAttente = ajouterPeriode(parcours, StatutParcours.EN_COURS,
                LocalDate.of(2026, 1, 5), null, StatutVerification.EN_ATTENTE, null);
        parcoursDepot.saveAndFlush(parcours);

        mockMvc.perform(get("/periodes").with(ConnexionSimulee.admin("admin@odc.bf")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[0].id").value(validee.getId()))
                .andExpect(jsonPath("$.content[1].id").value(refusee.getId()))
                .andExpect(jsonPath("$.content[2].id").value(enAttente.getId()));

        mockMvc.perform(get("/periodes").param("verification", "REFUSE")
                .with(ConnexionSimulee.admin("admin@odc.bf")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(refusee.getId()))
                .andExpect(jsonPath("$.content[0].motifRefus").value("Attestation illisible."))
                .andExpect(jsonPath("$.content[0].nouveauParcours").value(false))
                .andExpect(jsonPath("$.content[0].periodesValidees[0].id").value(validee.getId()));
    }

    // ---------- Controle d'acces ----------

    @Test
    void participantQuiListeVerifieOuTelechargeUneAttestationDUnAutreRecoit403() throws Exception {
        admin();
        Utilisateur awa = participant("awa@exemple.com");
        Utilisateur autre = participant("autre@exemple.com");
        Formation web = formation("Développement web");
        Parcours parcoursAutre = new Parcours(autre, web);
        PeriodeParcours periodeAutre = ajouterPeriode(parcoursAutre, StatutParcours.TERMINEE,
                LocalDate.of(2025, 1, 6), LocalDate.of(2025, 6, 30), StatutVerification.EN_ATTENTE, null);
        parcoursDepot.saveAndFlush(parcoursAutre);
        ajouterAttestation(periodeAutre, "attestation.pdf", CONTENU_PDF);

        // refus par @PreAuthorize (rôle PARTICIPANT), avec le message commun des 403
        mockMvc.perform(get("/periodes").with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403))
                .andExpect(jsonPath("$.message").value(MESSAGE_ROLE_REFUSE));

        mockMvc.perform(patch("/periodes/" + periodeAutre.getId() + "/verification")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"verification\":\"VALIDE\"}")
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403))
                .andExpect(jsonPath("$.message").value(MESSAGE_ROLE_REFUSE));

        mockMvc.perform(get("/periodes/" + periodeAutre.getId() + "/attestation")
                .with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403))
                .andExpect(jsonPath("$.message")
                        .value("Accès refusé : vous n'êtes pas autorisé à consulter cette attestation."));

        PeriodeParcours intacte = periodeParcoursDepot.findById(periodeAutre.getId()).orElseThrow();
        assertThat(intacte.getVerification()).isEqualTo(StatutVerification.EN_ATTENTE);
        assertThat(intacte.getMotifRefus()).isNull();
        verifyNoInteractions(serviceEmail);
    }

    @Test
    void sansUtilisateurConnecteLesEndpointsRenvoient401SansRienModifier() throws Exception {
        admin();
        Utilisateur awa = participant("awa@exemple.com");
        Formation web = formation("Développement web");
        Parcours parcours = new Parcours(awa, web);
        PeriodeParcours periode = ajouterPeriode(parcours, StatutParcours.EN_COURS, null, null,
                StatutVerification.EN_ATTENTE, null);
        parcoursDepot.saveAndFlush(parcours);

        mockMvc.perform(get("/periodes"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        mockMvc.perform(patch("/periodes/" + periode.getId() + "/verification")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"verification\":\"VALIDE\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/periodes/" + periode.getId() + "/attestation"))
                .andExpect(status().isUnauthorized());

        assertThat(periodeParcoursDepot.findById(periode.getId()).orElseThrow().getVerification())
                .isEqualTo(StatutVerification.EN_ATTENTE);
        verifyNoInteractions(serviceEmail);
    }

    @Test
    void utilisateurConnecteInconnuEnBaseRenvoie404() throws Exception {
        admin();
        Utilisateur awa = participant("awa@exemple.com");
        Formation web = formation("Développement web");
        Parcours parcours = new Parcours(awa, web);
        PeriodeParcours periode = ajouterPeriode(parcours, StatutParcours.EN_COURS, null, null,
                StatutVerification.EN_ATTENTE, null);
        parcoursDepot.saveAndFlush(parcours);

        mockMvc.perform(get("/periodes").with(ConnexionSimulee.admin("inconnu@exemple.com")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.message").value("Administrateur connecté introuvable."));

        mockMvc.perform(patch("/periodes/" + periode.getId() + "/verification")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"verification\":\"VALIDE\"}")
                .with(ConnexionSimulee.admin("inconnu@exemple.com")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Administrateur connecté introuvable."));

        mockMvc.perform(get("/periodes/" + periode.getId() + "/attestation")
                .with(participantConnecte("inconnu@exemple.com")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Utilisateur connecté introuvable."));
        verifyNoInteractions(serviceEmail);
    }

    // ---------- Validation et refus ----------

    @Test
    void adminValideUnePeriodeEnAttenteEnvoieLEmailEtElleComptePourLesStatistiques() throws Exception {
        admin();
        Utilisateur awa = participant("awa@exemple.com");
        Formation web = formation("Développement web");
        Parcours parcours = new Parcours(awa, web);
        PeriodeParcours periode = ajouterPeriode(parcours, StatutParcours.TERMINEE,
                LocalDate.of(2025, 1, 6), LocalDate.of(2025, 6, 30), StatutVerification.EN_ATTENTE, null);
        parcoursDepot.saveAndFlush(parcours);
        assertThat(participantsValides(web.getId(), StatutCompte.ACTIF)).isZero();

        mockMvc.perform(patch("/periodes/" + periode.getId() + "/verification")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"verification\":\"VALIDE\"}")
                .with(ConnexionSimulee.admin("admin@odc.bf")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(periode.getId()))
                .andExpect(jsonPath("$.verification").value("VALIDE"))
                .andExpect(jsonPath("$.motifRefus").value(nullValue()))
                .andExpect(jsonPath("$.nouveauParcours").value(false))
                .andExpect(jsonPath("$.periodesValidees.length()").value(1))
                .andExpect(jsonPath("$.periodesValidees[0].id").value(periode.getId()));

        PeriodeParcours validee = periodeParcoursDepot.findById(periode.getId()).orElseThrow();
        assertThat(validee.getVerification()).isEqualTo(StatutVerification.VALIDE);
        assertThat(validee.getMotifRefus()).isNull();
        verify(serviceEmail).reponseVerification(
                argThat(u -> u != null && "awa@exemple.com".equals(u.getEmail())),
                argThat(p -> p != null && periode.getId().equals(p.getId())
                        && p.getVerification() == StatutVerification.VALIDE));
        assertThat(participantsValides(web.getId(), StatutCompte.ACTIF)).isEqualTo(1);
    }

    @Test
    void adminRefuseUnePeriodeAvecMotifEnvoieLEmailEtGardeLHistoriqueValide() throws Exception {
        admin();
        Utilisateur awa = participant("awa@exemple.com");
        Formation web = formation("Développement web");
        Parcours parcours = new Parcours(awa, web);
        PeriodeParcours dejaValidee = ajouterPeriode(parcours, StatutParcours.TERMINEE,
                LocalDate.of(2024, 1, 8), LocalDate.of(2024, 6, 28), StatutVerification.VALIDE, null);
        PeriodeParcours aRefuser = ajouterPeriode(parcours, StatutParcours.TERMINEE,
                LocalDate.of(2025, 1, 6), LocalDate.of(2025, 6, 30), StatutVerification.EN_ATTENTE, null);
        parcoursDepot.saveAndFlush(parcours);

        mockMvc.perform(patch("/periodes/" + aRefuser.getId() + "/verification")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"verification\":\"REFUSE\",\"motifRefus\":\"  Attestation illisible.  \"}")
                .with(ConnexionSimulee.admin("admin@odc.bf")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verification").value("REFUSE"))
                .andExpect(jsonPath("$.motifRefus").value("Attestation illisible."))
                .andExpect(jsonPath("$.nouveauParcours").value(false))
                .andExpect(jsonPath("$.periodesValidees.length()").value(1))
                .andExpect(jsonPath("$.periodesValidees[0].id").value(dejaValidee.getId()));

        PeriodeParcours refusee = periodeParcoursDepot.findById(aRefuser.getId()).orElseThrow();
        assertThat(refusee.getVerification()).isEqualTo(StatutVerification.REFUSE);
        assertThat(refusee.getMotifRefus()).isEqualTo("Attestation illisible.");
        PeriodeParcours validee = periodeParcoursDepot.findById(dejaValidee.getId()).orElseThrow();
        assertThat(validee.getVerification()).isEqualTo(StatutVerification.VALIDE);
        verify(serviceEmail).reponseVerification(
                argThat(u -> u != null && "awa@exemple.com".equals(u.getEmail())),
                argThat(p -> p != null && aRefuser.getId().equals(p.getId())
                        && p.getVerification() == StatutVerification.REFUSE
                        && "Attestation illisible.".equals(p.getMotifRefus())));
    }

    @Test
    void refuserSansMotifOuAvecRequeteInvalideRenvoie400SansModifierLaPeriode() throws Exception {
        admin();
        Utilisateur awa = participant("awa@exemple.com");
        Formation web = formation("Développement web");
        Parcours parcours = new Parcours(awa, web);
        PeriodeParcours periode = ajouterPeriode(parcours, StatutParcours.TERMINEE,
                LocalDate.of(2025, 1, 6), LocalDate.of(2025, 6, 30), StatutVerification.EN_ATTENTE, null);
        parcoursDepot.saveAndFlush(parcours);
        String url = "/periodes/" + periode.getId() + "/verification";

        mockMvc.perform(patch(url).contentType(MediaType.APPLICATION_JSON)
                .content("{\"verification\":\"REFUSE\"}")
                .with(ConnexionSimulee.admin("admin@odc.bf")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("Le motif du refus est obligatoire."));

        mockMvc.perform(patch(url).contentType(MediaType.APPLICATION_JSON)
                .content("{\"verification\":\"REFUSE\",\"motifRefus\":\"   \"}")
                .with(ConnexionSimulee.admin("admin@odc.bf")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le motif du refus est obligatoire."));

        mockMvc.perform(patch(url).contentType(MediaType.APPLICATION_JSON)
                .content("{\"verification\":\"EN_ATTENTE\"}")
                .with(ConnexionSimulee.admin("admin@odc.bf")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("La décision doit être VALIDE ou REFUSE."));

        mockMvc.perform(patch(url).contentType(MediaType.APPLICATION_JSON)
                .content("{}")
                .with(ConnexionSimulee.admin("admin@odc.bf")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Certains champs sont invalides."))
                .andExpect(jsonPath("$.champs[0].champ").value("verification"))
                .andExpect(jsonPath("$.champs[0].message").value("La vérification est obligatoire."));

        mockMvc.perform(patch(url).contentType(MediaType.APPLICATION_JSON)
                .content("{\"verification\":\"REFUSE\",\"motifRefus\":\"" + "a".repeat(501) + "\"}")
                .with(ConnexionSimulee.admin("admin@odc.bf")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Certains champs sont invalides."))
                .andExpect(jsonPath("$.champs[0].champ").value("motifRefus"));

        mockMvc.perform(patch(url).contentType(MediaType.APPLICATION_JSON)
                .content("{\"verification\":\"INCONNU\"}")
                .with(ConnexionSimulee.admin("admin@odc.bf")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le corps de la requête est absent ou mal formé."));

        mockMvc.perform(patch(url).contentType(MediaType.TEXT_PLAIN).content("{}")
                .with(ConnexionSimulee.admin("admin@odc.bf")))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value(415))
                .andExpect(jsonPath("$.message").value("Le contenu de la requête doit être au format JSON."));

        PeriodeParcours intacte = periodeParcoursDepot.findById(periode.getId()).orElseThrow();
        assertThat(intacte.getVerification()).isEqualTo(StatutVerification.EN_ATTENTE);
        assertThat(intacte.getMotifRefus()).isNull();
        verifyNoInteractions(serviceEmail);
    }

    @Test
    void verifierUnePeriodeInconnueOuDejaVerifieeRenvoie404Ou409() throws Exception {
        admin();
        Utilisateur awa = participant("awa@exemple.com");
        Formation web = formation("Développement web");
        Parcours parcours = new Parcours(awa, web);
        PeriodeParcours dejaValidee = ajouterPeriode(parcours, StatutParcours.TERMINEE,
                null, null, StatutVerification.VALIDE, null);
        PeriodeParcours dejaRefusee = ajouterPeriode(parcours, StatutParcours.TERMINEE,
                null, null, StatutVerification.REFUSE, "Ancien motif.");
        parcoursDepot.saveAndFlush(parcours);

        mockMvc.perform(patch("/periodes/999999/verification")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"verification\":\"VALIDE\"}")
                .with(ConnexionSimulee.admin("admin@odc.bf")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.message").value("Période introuvable."));

        mockMvc.perform(patch("/periodes/" + dejaValidee.getId() + "/verification")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"verification\":\"REFUSE\",\"motifRefus\":\"Nouveau motif.\"}")
                .with(ConnexionSimulee.admin("admin@odc.bf")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message").value("Cette période a déjà été vérifiée."));

        mockMvc.perform(patch("/periodes/" + dejaRefusee.getId() + "/verification")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"verification\":\"VALIDE\"}")
                .with(ConnexionSimulee.admin("admin@odc.bf")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Cette période a déjà été vérifiée."));

        assertThat(periodeParcoursDepot.findById(dejaValidee.getId()).orElseThrow().getVerification())
                .isEqualTo(StatutVerification.VALIDE);
        assertThat(periodeParcoursDepot.findById(dejaRefusee.getId()).orElseThrow().getMotifRefus())
                .isEqualTo("Ancien motif.");
        verifyNoInteractions(serviceEmail);
    }

    // ---------- Telechargement de l'attestation ----------

    @Test
    void proprietaireEtAdminTelechargentLAttestationMaisPasUnAutreParticipant() throws Exception {
        admin();
        Utilisateur awa = participant("awa@exemple.com");
        Utilisateur autre = participant("autre@exemple.com");
        Formation web = formation("Développement web");
        Parcours parcours = new Parcours(awa, web);
        PeriodeParcours periode = ajouterPeriode(parcours, StatutParcours.TERMINEE,
                LocalDate.of(2025, 1, 6), LocalDate.of(2025, 6, 30), StatutVerification.EN_ATTENTE, null);
        parcoursDepot.saveAndFlush(parcours);
        ajouterAttestation(periode, "mon attestation.pdf", CONTENU_PDF);
        String url = "/periodes/" + periode.getId() + "/attestation";

        mockMvc.perform(get(url).with(participantConnecte("awa@exemple.com")))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_PDF_VALUE))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("attachment")))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("attestation.pdf")))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(content().bytes(CONTENU_PDF));

        mockMvc.perform(get(url).with(ConnexionSimulee.admin("admin@odc.bf")))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_PDF_VALUE))
                .andExpect(content().bytes(CONTENU_PDF));

        mockMvc.perform(get(url).with(participantConnecte("autre@exemple.com")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403))
                .andExpect(jsonPath("$.message")
                        .value("Accès refusé : vous n'êtes pas autorisé à consulter cette attestation."));
    }

    @Test
    void telechargerUneAttestationDontLEmplacementSortDuDossierRenvoie404SansDivulguerLeFichier()
            throws Exception {
        admin();
        Utilisateur awa = participant("awa@exemple.com");
        Formation web = formation("Développement web");
        Parcours parcours = new Parcours(awa, web);
        PeriodeParcours periode = ajouterPeriode(parcours, StatutParcours.TERMINEE,
                LocalDate.of(2025, 1, 6), LocalDate.of(2025, 6, 30), StatutVerification.EN_ATTENTE, null);
        parcoursDepot.saveAndFlush(parcours);

        String nomVoisin = "secret-voisin-" + UUID.randomUUID() + ".pdf";
        Path voisin = DOSSIER_ATTESTATIONS.resolveSibling(nomVoisin);
        byte[] secret = "SECRET-A-NE-PAS-DIVULGUER".getBytes(StandardCharsets.UTF_8);
        Files.write(voisin, secret);
        try {
            attestationDepot.saveAndFlush(new Attestation(periode, "secret.pdf", TypeFichier.PDF,
                    secret.length, "../" + nomVoisin));

            mockMvc.perform(get("/periodes/" + periode.getId() + "/attestation")
                    .with(ConnexionSimulee.admin("admin@odc.bf")))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(404))
                    .andExpect(jsonPath("$.message").value("Le fichier de l'attestation est introuvable."));
        } finally {
            Files.deleteIfExists(voisin);
        }
    }

    @Test
    void telechargerUneAttestationInexistanteOuUnFichierManquantRenvoie404() throws Exception {
        admin();
        Utilisateur awa = participant("awa@exemple.com");
        Formation web = formation("Développement web");
        Parcours parcours = new Parcours(awa, web);
        PeriodeParcours sansAttestation = ajouterPeriode(parcours, StatutParcours.EN_COURS, null, null,
                StatutVerification.VALIDE, null);
        PeriodeParcours fichierManquant = ajouterPeriode(parcours, StatutParcours.EN_COURS, null, null,
                StatutVerification.EN_ATTENTE, null);
        parcoursDepot.saveAndFlush(parcours);
        attestationDepot.saveAndFlush(new Attestation(fichierManquant, "absente.pdf", TypeFichier.PDF,
                CONTENU_PDF.length, "fichier-absent-" + UUID.randomUUID() + ".pdf"));

        mockMvc.perform(get("/periodes/" + sansAttestation.getId() + "/attestation")
                .with(ConnexionSimulee.admin("admin@odc.bf")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.message").value("Attestation introuvable."));

        mockMvc.perform(get("/periodes/" + fichierManquant.getId() + "/attestation")
                .with(ConnexionSimulee.admin("admin@odc.bf")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Le fichier de l'attestation est introuvable."));

        mockMvc.perform(get("/periodes/999999/attestation")
                .with(ConnexionSimulee.admin("admin@odc.bf")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Période introuvable."));
    }

    // ---------- Outils ----------

    private static Path creerDossierTemporaire() {
        try {
            return Files.createTempDirectory("odc-attestations-verification-");
        } catch (IOException e) {
            throw new IllegalStateException("Impossible de creer le dossier temporaire des attestations", e);
        }
    }

    private Utilisateur admin() {
        return utilisateurDepot.saveAndFlush(
                new Utilisateur("Traoré", "ODC", "admin@odc.bf", Role.ADMIN, StatutCompte.ACTIF));
    }

    private Utilisateur participant(String email) {
        return utilisateurDepot.saveAndFlush(
                new Utilisateur("Kaboré", "Awa", email, Role.PARTICIPANT, StatutCompte.ACTIF));
    }

    private Formation formation(String intitule) {
        return formationDepot.saveAndFlush(new Formation(intitule));
    }

    private PeriodeParcours ajouterPeriode(Parcours parcours, StatutParcours statut,
            LocalDate dateDebut, LocalDate dateFin, StatutVerification verification, String motif) {
        PeriodeParcours periode = parcours.ajouterPeriode(statut, dateDebut, dateFin, false);
        if (verification == StatutVerification.VALIDE) {
            periode.valider();
        } else if (verification == StatutVerification.REFUSE) {
            periode.refuser(motif);
        }
        ReflectionTestUtils.setField(periode, "dateDeclaration",
                LocalDateTime.of(2025, 1, 1, 10, 0).plusMinutes(compteurDeclaration++));
        return periode;
    }

    private Attestation ajouterAttestation(PeriodeParcours periode, String nom, byte[] contenu)
            throws IOException {
        String emplacement = UUID.randomUUID() + ".pdf";
        Files.createDirectories(DOSSIER_ATTESTATIONS);
        Files.write(DOSSIER_ATTESTATIONS.resolve(emplacement), contenu);
        return attestationDepot.saveAndFlush(
                new Attestation(periode, nom, TypeFichier.PDF, contenu.length, emplacement));
    }

    private long participantsValides(Long formationId, StatutCompte statut) {
        return depotStatistiques.compterParticipantsParFormationEtStatut().stream()
                .filter(ligne -> formationId.equals(((Number) ligne[0]).longValue()))
                .filter(ligne -> statut.name().equals(String.valueOf(ligne[2])))
                .mapToLong(ligne -> ((Number) ligne[3]).longValue())
                .sum();
    }

    private static RequestPostProcessor participantConnecte(String email) {
        return ConnexionSimulee.participant(email);
    }
}
