package com.odc.backend.controleur;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;

import com.odc.backend.ConnexionSimulee;
import com.odc.backend.SecuriteDesMethodesPourTests;
import com.odc.backend.dto.FormationReponse;
import com.odc.backend.dto.ParcoursReponse;
import com.odc.backend.dto.PeriodeParcoursReponse;
import com.odc.backend.entite.StatutParcours;
import com.odc.backend.entite.StatutVerification;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;
import com.odc.backend.service.ServiceParcours;

/**
 * Tests de la couche web des endpoints /moi/parcours et /moi/periodes (US 10),
 * sans base de donnees : le service est remplace par un mock. Complete les
 * tests d'integration ParcoursEndpointsTest (Testcontainers).
 */
@WebMvcTest(ControleurParcours.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(SecuriteDesMethodesPourTests.class)
class ControleurParcoursTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ServiceParcours serviceParcours;

    @Test
    void listeMesParcoursAvecLeursFormationsEtPeriodes() throws Exception {
        PeriodeParcoursReponse periode = new PeriodeParcoursReponse(30L, LocalDate.of(2024, 1, 8),
                LocalDate.of(2024, 6, 28), StatutParcours.TERMINEE, true, StatutVerification.VALIDE,
                null, LocalDateTime.of(2024, 7, 1, 10, 0));
        when(serviceParcours.lister(argThat(p -> p != null && "awa@exemple.com".equals(p.getName())),
                any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(new ParcoursReponse(20L,
                        new FormationReponse(11L, "Data analyst"), List.of(periode))),
                        PageRequest.of(0, 20), 1));

        mockMvc.perform(get("/moi/parcours").with(participant("awa@exemple.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.content[0].id").value(20))
                .andExpect(jsonPath("$.content[0].formation.intitule").value("Data analyst"))
                .andExpect(jsonPath("$.content[0].periodes[0].id").value(30))
                .andExpect(jsonPath("$.content[0].periodes[0].dateDebut").value("2024-01-08"))
                .andExpect(jsonPath("$.content[0].periodes[0].dateFin").value("2024-06-28"))
                .andExpect(jsonPath("$.content[0].periodes[0].statut").value("TERMINEE"))
                .andExpect(jsonPath("$.content[0].periodes[0].certificatObtenu").value(true))
                .andExpect(jsonPath("$.content[0].periodes[0].verification").value("VALIDE"));
    }

    @Test
    void listeAvecUnParticipantConnecteInconnuEnBaseRenvoie404() throws Exception {
        when(serviceParcours.lister(argThat(p -> p != null && "inconnu@exemple.com".equals(p.getName())),
                any(Pageable.class)))
                .thenThrow(new RessourceIntrouvableException("Participant connecté introuvable."));

        mockMvc.perform(get("/moi/parcours").with(participant("inconnu@exemple.com")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.message").value("Participant connecté introuvable."));
    }

    @Test
    void sansUtilisateurConnecteRenvoie401SansAppelerLeService() throws Exception {
        mockMvc.perform(get("/moi/parcours"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        verifyNoInteractions(serviceParcours);
    }

    @Test
    void unAdministrateurRecoit403SansAppelerLeService() throws Exception {
        mockMvc.perform(get("/moi/parcours").with(ConnexionSimulee.admin("admin@odc.bf")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
        mockMvc.perform(delete("/moi/periodes/21").with(ConnexionSimulee.admin("admin@odc.bf")))
                .andExpect(status().isForbidden());
        verifyNoInteractions(serviceParcours);
    }

    @Test
    void declarationRenvoye201AvecLocationEtPeriodeEnAttente() throws Exception {
        when(serviceParcours.declarer(any(Principal.class), eq(3L), eq(LocalDate.of(2025, 1, 6)),
                eq(LocalDate.of(2025, 6, 30)), eq(StatutParcours.TERMINEE), eq(true),
                any(MultipartFile.class)))
                .thenReturn(new PeriodeParcoursReponse(21L, LocalDate.of(2025, 1, 6),
                        LocalDate.of(2025, 6, 30), StatutParcours.TERMINEE, true,
                        StatutVerification.EN_ATTENTE, null, LocalDateTime.of(2025, 1, 6, 9, 0)));

        mockMvc.perform(multipart("/moi/parcours")
                .file(fichierPdf())
                .param("formationId", "3")
                .param("dateDebut", "2025-01-06")
                .param("dateFin", "2025-06-30")
                .param("statut", "TERMINEE")
                .param("certificatObtenu", "true")
                .with(participant("awa@exemple.com")))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/moi/periodes/21"))
                .andExpect(jsonPath("$.id").value(21))
                .andExpect(jsonPath("$.statut").value("TERMINEE"))
                .andExpect(jsonPath("$.verification").value("EN_ATTENTE"));
    }

    @Test
    void declarationSansFichierRenvoie400() throws Exception {
        mockMvc.perform(multipart("/moi/parcours")
                .param("formationId", "3")
                .param("statut", "EN_COURS")
                .with(participant("awa@exemple.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("Le fichier est obligatoire."));
        verifyNoInteractions(serviceParcours);
    }

    @Test
    void declarationSansChampObligatoireOuAvecParametreInvalideRenvoie400() throws Exception {
        mockMvc.perform(multipart("/moi/parcours")
                .file(fichierPdf())
                .param("statut", "EN_COURS")
                .with(participant("awa@exemple.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le paramètre « formationId » est obligatoire."));

        mockMvc.perform(multipart("/moi/parcours")
                .file(fichierPdf())
                .param("formationId", "3")
                .with(participant("awa@exemple.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le paramètre « statut » est obligatoire."));

        mockMvc.perform(multipart("/moi/parcours")
                .file(fichierPdf())
                .param("formationId", "3")
                .param("statut", "INCONNU")
                .with(participant("awa@exemple.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le paramètre « statut » a une valeur invalide."));

        mockMvc.perform(multipart("/moi/parcours")
                .file(fichierPdf())
                .param("formationId", "3")
                .param("dateDebut", "2025-13-40")
                .param("statut", "EN_COURS")
                .with(participant("awa@exemple.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le paramètre « dateDebut » a une valeur invalide."));

        verifyNoInteractions(serviceParcours);
    }

    @Test
    void declarationAvecUnAutreTypeDeContenuRenvoie415() throws Exception {
        mockMvc.perform(post("/moi/parcours")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
                .with(participant("awa@exemple.com")))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value(415))
                .andExpect(jsonPath("$.message")
                        .value("Le contenu de la requête doit être au format multipart/form-data."));
        verifyNoInteractions(serviceParcours);
    }

    @Test
    void declarationDUnFichierRefuseOuTropVolumineuxRenvoie400() throws Exception {
        doThrow(new RequeteInvalideException("Le fichier doit être une attestation PDF, JPG ou PNG."))
                .when(serviceParcours).declarer(any(Principal.class), any(), any(), any(),
                        any(StatutParcours.class), anyBoolean(), any(MultipartFile.class));
        mockMvc.perform(multipart("/moi/parcours")
                .file(fichierPdf())
                .param("formationId", "3")
                .param("statut", "EN_COURS")
                .with(participant("awa@exemple.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Le fichier doit être une attestation PDF, JPG ou PNG."));

        doThrow(new MaxUploadSizeExceededException(10L * 1024 * 1024))
                .when(serviceParcours).declarer(any(Principal.class), any(), any(), any(),
                        any(StatutParcours.class), anyBoolean(), any(MultipartFile.class));
        mockMvc.perform(multipart("/moi/parcours")
                .file(fichierPdf())
                .param("formationId", "3")
                .param("statut", "EN_COURS")
                .with(participant("awa@exemple.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le fichier ne doit pas dépasser 10 Mo."));
    }

    @Test
    void declarationEnConflitDeDatesRenvoie409() throws Exception {
        doThrow(new ConflitException("Ces dates chevauchent une période existante pour cette formation."))
                .when(serviceParcours).declarer(any(Principal.class), any(), any(), any(),
                        any(StatutParcours.class), anyBoolean(), any(MultipartFile.class));

        mockMvc.perform(multipart("/moi/parcours")
                .file(fichierPdf())
                .param("formationId", "3")
                .param("statut", "EN_COURS")
                .with(participant("awa@exemple.com")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message")
                        .value("Ces dates chevauchent une période existante pour cette formation."));
    }

    @Test
    void modificationRenvoyeLaPeriodeMiseAJour() throws Exception {
        when(serviceParcours.modifier(any(Principal.class), eq(21L), eq(LocalDate.of(2025, 1, 8)),
                isNull(), eq(StatutParcours.EN_COURS), eq(false), isNull()))
                .thenReturn(new PeriodeParcoursReponse(21L, LocalDate.of(2025, 1, 8), null,
                        StatutParcours.EN_COURS, false, StatutVerification.EN_ATTENTE, null,
                        LocalDateTime.of(2025, 1, 6, 9, 0)));

        mockMvc.perform(multipart(HttpMethod.PUT, "/moi/periodes/21")
                .param("dateDebut", "2025-01-08")
                .param("statut", "EN_COURS")
                .with(participant("awa@exemple.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(21))
                .andExpect(jsonPath("$.statut").value("EN_COURS"))
                .andExpect(jsonPath("$.verification").value("EN_ATTENTE"));

        verify(serviceParcours).modifier(argThat(p -> p != null && "awa@exemple.com".equals(p.getName())),
                eq(21L), eq(LocalDate.of(2025, 1, 8)), isNull(), eq(StatutParcours.EN_COURS), eq(false),
                isNull());
    }

    @Test
    void suppressionRenvoye204() throws Exception {
        mockMvc.perform(delete("/moi/periodes/21").with(participant("awa@exemple.com")))
                .andExpect(status().isNoContent());

        verify(serviceParcours).supprimer(
                argThat(p -> p != null && "awa@exemple.com".equals(p.getName())), eq(21L));
    }

    @Test
    void modificationOuSuppressionDunePeriodeInconnueRenvoie404() throws Exception {
        doThrow(new RessourceIntrouvableException("Période introuvable."))
                .when(serviceParcours).modifier(any(Principal.class), eq(999L), any(), any(),
                        any(StatutParcours.class), anyBoolean(), any());
        doThrow(new RessourceIntrouvableException("Période introuvable."))
                .when(serviceParcours).supprimer(any(Principal.class), eq(999L));

        mockMvc.perform(multipart(HttpMethod.PUT, "/moi/periodes/999")
                .param("statut", "EN_COURS")
                .with(participant("awa@exemple.com")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Période introuvable."));

        mockMvc.perform(delete("/moi/periodes/999").with(participant("awa@exemple.com")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Période introuvable."));
    }

    @Test
    void modificationOuSuppressionDunePeriodeValideRenvoie409() throws Exception {
        doThrow(new ConflitException("Une période validée ne peut pas être modifiée."))
                .when(serviceParcours).modifier(any(Principal.class), eq(21L), any(), any(),
                        any(StatutParcours.class), anyBoolean(), any());
        doThrow(new ConflitException("Une période validée ne peut pas être supprimée."))
                .when(serviceParcours).supprimer(any(Principal.class), eq(21L));

        mockMvc.perform(multipart(HttpMethod.PUT, "/moi/periodes/21")
                .param("statut", "EN_COURS")
                .with(participant("awa@exemple.com")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message").value("Une période validée ne peut pas être modifiée."));

        mockMvc.perform(delete("/moi/periodes/21").with(participant("awa@exemple.com")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Une période validée ne peut pas être supprimée."));
    }

    private static MockMultipartFile fichierPdf() {
        return new MockMultipartFile("fichier", "attestation.pdf", "application/pdf",
                "%PDF-1.7\ncontenu".getBytes(StandardCharsets.ISO_8859_1));
    }

    private static RequestPostProcessor participant(String email) {
        return ConnexionSimulee.participant(email);
    }
}
