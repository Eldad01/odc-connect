package com.odc.backend.controleur;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.odc.backend.ConnexionSimulee;
import com.odc.backend.SecuriteDesMethodesPourTests;
import com.odc.backend.dto.FormationReponse;
import com.odc.backend.dto.ParticipantReponse;
import com.odc.backend.dto.PeriodeParcoursReponse;
import com.odc.backend.dto.PeriodeVerificationReponse;
import com.odc.backend.dto.VerificationPeriodeRequete;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.StatutParcours;
import com.odc.backend.entite.StatutVerification;
import com.odc.backend.exception.AccesRefuseException;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;
import com.odc.backend.service.ServiceAttestations;
import com.odc.backend.service.ServiceAttestations.TelechargementAttestation;
import com.odc.backend.service.ServiceVerificationPeriodes;

/**
 * Tests de la couche web de la verification des formations suivies (US 10,
 * tache 5), sans base de donnees : les services sont remplaces par des mocks.
 * Complete les tests d'integration VerificationPeriodesEndpointsTest.
 */
@WebMvcTest(ControleurVerificationPeriodes.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(SecuriteDesMethodesPourTests.class)
class ControleurVerificationPeriodesTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ServiceVerificationPeriodes serviceVerificationPeriodes;
    @MockitoBean
    private ServiceAttestations serviceAttestations;

    @Test
    void adminListeLesPeriodesEnAttenteAvecLHistorique() throws Exception {
        PeriodeVerificationReponse item = itemVerification(StatutVerification.EN_ATTENTE, null, false);
        when(serviceVerificationPeriodes.lister(
                argThat(p -> p != null && "admin@odc.bf".equals(p.getName())),
                eq(StatutVerification.EN_ATTENTE), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(item), PageRequest.of(0, 20), 1));

        mockMvc.perform(get("/periodes").param("verification", "EN_ATTENTE").with(admin("admin@odc.bf")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.content[0].id").value(30))
                .andExpect(jsonPath("$.content[0].parcoursId").value(20))
                .andExpect(jsonPath("$.content[0].formation.intitule").value("Data analyst"))
                .andExpect(jsonPath("$.content[0].participant.email").value("awa@exemple.com"))
                .andExpect(jsonPath("$.content[0].dateDebut").value("2025-01-06"))
                .andExpect(jsonPath("$.content[0].dateFin").value("2025-06-30"))
                .andExpect(jsonPath("$.content[0].statut").value("TERMINEE"))
                .andExpect(jsonPath("$.content[0].certificatObtenu").value(true))
                .andExpect(jsonPath("$.content[0].verification").value("EN_ATTENTE"))
                .andExpect(jsonPath("$.content[0].nouveauParcours").value(false))
                .andExpect(jsonPath("$.content[0].periodesValidees[0].id").value(29))
                .andExpect(jsonPath("$.content[0].periodesValidees[0].verification").value("VALIDE"));
    }

    @Test
    void listeSansFiltreTransmetUnFiltreNul() throws Exception {
        when(serviceVerificationPeriodes.lister(
                argThat(p -> p != null && "admin@odc.bf".equals(p.getName())),
                isNull(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));

        mockMvc.perform(get("/periodes").with(admin("admin@odc.bf")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        verify(serviceVerificationPeriodes).lister(
                argThat(p -> p != null && "admin@odc.bf".equals(p.getName())),
                isNull(), argThat(p -> p.getPageSize() == 20));
    }

    @Test
    void filtreDeVerificationInconnuRenvoie400() throws Exception {
        mockMvc.perform(get("/periodes").param("verification", "INCONNU").with(admin("admin@odc.bf")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("Le paramètre « verification » a une valeur invalide."));
        verifyNoInteractions(serviceVerificationPeriodes, serviceAttestations);
    }

    @Test
    void participantQuiListeLesPeriodesRecoit403() throws Exception {
        // refusé par @PreAuthorize avant d'atteindre le service
        mockMvc.perform(get("/periodes").with(participant("awa@exemple.com")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403))
                .andExpect(jsonPath("$.message")
                        .value("Accès refusé : vous n'avez pas le droit d'effectuer cette action."));
        verifyNoInteractions(serviceVerificationPeriodes);
    }

    @Test
    void listeAvecUnAdministrateurConnecteInconnuEnBaseRenvoie404() throws Exception {
        when(serviceVerificationPeriodes.lister(
                argThat(p -> p != null && "inconnu@exemple.com".equals(p.getName())), isNull(), any(Pageable.class)))
                .thenThrow(new RessourceIntrouvableException("Administrateur connecté introuvable."));

        mockMvc.perform(get("/periodes").with(admin("inconnu@exemple.com")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.message").value("Administrateur connecté introuvable."));
    }

    @Test
    void adminValideUnePeriodeEtRecoitLaPeriodeMiseAJour() throws Exception {
        PeriodeVerificationReponse validee = itemVerification(StatutVerification.VALIDE, null, false);
        when(serviceVerificationPeriodes.verifier(
                argThat(p -> p != null && "admin@odc.bf".equals(p.getName())), eq(30L),
                argThat(r -> r != null && r.verification() == StatutVerification.VALIDE)))
                .thenReturn(validee);

        mockMvc.perform(patch("/periodes/30/verification")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"verification\":\"VALIDE\"}")
                .with(admin("admin@odc.bf")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(30))
                .andExpect(jsonPath("$.verification").value("VALIDE"))
                .andExpect(jsonPath("$.motifRefus").value(nullValue()))
                .andExpect(jsonPath("$.nouveauParcours").value(false));

        verify(serviceVerificationPeriodes).verifier(
                argThat(p -> p != null && "admin@odc.bf".equals(p.getName())), eq(30L),
                argThat(r -> r != null && r.verification() == StatutVerification.VALIDE
                        && r.motifRefus() == null));
    }

    @Test
    void adminRefuseUnePeriodeAvecMotif() throws Exception {
        PeriodeVerificationReponse refusee = itemVerification(StatutVerification.REFUSE,
                "Attestation illisible.", true);
        when(serviceVerificationPeriodes.verifier(
                argThat(p -> p != null && "admin@odc.bf".equals(p.getName())), eq(30L),
                argThat(r -> r != null && r.verification() == StatutVerification.REFUSE
                        && "Attestation illisible.".equals(r.motifRefus()))))
                .thenReturn(refusee);

        mockMvc.perform(patch("/periodes/30/verification")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"verification\":\"REFUSE\",\"motifRefus\":\"Attestation illisible.\"}")
                .with(admin("admin@odc.bf")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verification").value("REFUSE"))
                .andExpect(jsonPath("$.motifRefus").value("Attestation illisible."))
                .andExpect(jsonPath("$.nouveauParcours").value(true));
    }

    @Test
    void verificationSansDecisionOuAvecMotifTropLongRenvoie400SansAppelerLeService() throws Exception {
        mockMvc.perform(patch("/periodes/30/verification")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
                .with(admin("admin@odc.bf")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("Certains champs sont invalides."))
                .andExpect(jsonPath("$.champs[0].champ").value("verification"))
                .andExpect(jsonPath("$.champs[0].message").value("La vérification est obligatoire."));

        String motifTropLong = "a".repeat(501);
        mockMvc.perform(patch("/periodes/30/verification")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"verification\":\"REFUSE\",\"motifRefus\":\"" + motifTropLong + "\"}")
                .with(admin("admin@odc.bf")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Certains champs sont invalides."))
                .andExpect(jsonPath("$.champs[0].champ").value("motifRefus"))
                .andExpect(jsonPath("$.champs[0].message")
                        .value("Le motif du refus ne doit pas dépasser 500 caractères."));
        verifyNoInteractions(serviceVerificationPeriodes, serviceAttestations);
    }

    @Test
    void refuserSansMotifRenvoie400AvecLeMessageDuService() throws Exception {
        when(serviceVerificationPeriodes.verifier(any(), eq(30L), any(VerificationPeriodeRequete.class)))
                .thenThrow(new RequeteInvalideException("Le motif du refus est obligatoire."));

        mockMvc.perform(patch("/periodes/30/verification")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"verification\":\"REFUSE\"}")
                .with(admin("admin@odc.bf")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("Le motif du refus est obligatoire."));
    }

    @Test
    void corpsJsonIllisibleOuMauvaisTypeDeContenuRenvoie400Ou415() throws Exception {
        mockMvc.perform(patch("/periodes/30/verification")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"verification\":")
                .with(admin("admin@odc.bf")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("Le corps de la requête est absent ou mal formé."));

        mockMvc.perform(patch("/periodes/30/verification")
                .contentType(MediaType.TEXT_PLAIN)
                .content("{}")
                .with(admin("admin@odc.bf")))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value(415))
                .andExpect(jsonPath("$.message").value("Le contenu de la requête doit être au format JSON."));
        verifyNoInteractions(serviceVerificationPeriodes, serviceAttestations);
    }

    @Test
    void verifierUnePeriodeInconnueOuDejaVerifieeRenvoie404Ou409() throws Exception {
        when(serviceVerificationPeriodes.verifier(any(), eq(999L), any(VerificationPeriodeRequete.class)))
                .thenThrow(new RessourceIntrouvableException("Période introuvable."));
        when(serviceVerificationPeriodes.verifier(any(), eq(30L), any(VerificationPeriodeRequete.class)))
                .thenThrow(new ConflitException("Cette période a déjà été vérifiée."));

        mockMvc.perform(patch("/periodes/999/verification")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"verification\":\"VALIDE\"}")
                .with(admin("admin@odc.bf")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.message").value("Période introuvable."));

        mockMvc.perform(patch("/periodes/30/verification")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"verification\":\"VALIDE\"}")
                .with(admin("admin@odc.bf")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message").value("Cette période a déjà été vérifiée."));
    }

    @Test
    void participantQuiEssaieDeVerifierRecoit403() throws Exception {
        // refusé par @PreAuthorize avant d'atteindre le service
        mockMvc.perform(patch("/periodes/30/verification")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"verification\":\"VALIDE\"}")
                .with(participant("awa@exemple.com")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403))
                .andExpect(jsonPath("$.message")
                        .value("Accès refusé : vous n'avez pas le droit d'effectuer cette action."));
        verifyNoInteractions(serviceVerificationPeriodes);
    }

    @Test
    void sansUtilisateurConnecteRenvoie401SansAppelerLesServices() throws Exception {
        mockMvc.perform(get("/periodes"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        mockMvc.perform(get("/periodes/30/attestation"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(serviceVerificationPeriodes, serviceAttestations);
    }

    @Test
    void telechargementDeLAttestationRenvoyeLeFichierAvecLesEnTetesSecurises() throws Exception {
        byte[] contenu = "%PDF-1.7\ncontenu".getBytes(StandardCharsets.ISO_8859_1);
        when(serviceAttestations.telecharger(
                argThat(p -> p != null && "awa@exemple.com".equals(p.getName())), eq(30L)))
                .thenReturn(new TelechargementAttestation(new ByteArrayResource(contenu),
                        "mon attestation.pdf", MediaType.APPLICATION_PDF, contenu.length));

        mockMvc.perform(get("/periodes/30/attestation").with(participant("awa@exemple.com")))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_PDF_VALUE))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("attachment")))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        containsString("attestation.pdf")))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(content().bytes(contenu));
    }

    @Test
    void telechargementRefuseOuIntrouvableRenvoie403Ou404() throws Exception {
        when(serviceAttestations.telecharger(any(), eq(30L)))
                .thenThrow(new AccesRefuseException(
                        "Accès refusé : vous n'êtes pas autorisé à consulter cette attestation."));
        when(serviceAttestations.telecharger(any(), eq(999L)))
                .thenThrow(new RessourceIntrouvableException("Période introuvable."));

        mockMvc.perform(get("/periodes/30/attestation").with(participant("autre@exemple.com")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403))
                .andExpect(jsonPath("$.message")
                        .value("Accès refusé : vous n'êtes pas autorisé à consulter cette attestation."));

        mockMvc.perform(get("/periodes/999/attestation").with(admin("admin@odc.bf")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.message").value("Période introuvable."));
    }

    // ---------- Outils ----------

    private static PeriodeVerificationReponse itemVerification(StatutVerification verification,
            String motifRefus, boolean nouveauParcours) {
        List<PeriodeParcoursReponse> historique = nouveauParcours
                ? List.of()
                : List.of(new PeriodeParcoursReponse(29L, LocalDate.of(2024, 1, 8),
                        LocalDate.of(2024, 6, 28), StatutParcours.TERMINEE, false,
                        StatutVerification.VALIDE, null, LocalDateTime.of(2024, 7, 1, 10, 0)));
        return new PeriodeVerificationReponse(30L, 20L, new FormationReponse(10L, "Data analyst"),
                new ParticipantReponse(1L, "Kaboré", "Awa", "awa@exemple.com", StatutCompte.ACTIF),
                LocalDate.of(2025, 1, 6), LocalDate.of(2025, 6, 30), StatutParcours.TERMINEE, true,
                verification, motifRefus, LocalDateTime.of(2025, 1, 6, 9, 0), nouveauParcours, historique);
    }

    private static RequestPostProcessor admin(String email) {
        return ConnexionSimulee.admin(email);
    }

    private static RequestPostProcessor participant(String email) {
        return ConnexionSimulee.participant(email);
    }
}
