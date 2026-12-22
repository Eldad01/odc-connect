package com.odc.backend.controleur;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.odc.backend.dto.ParticipantCreationRequete;
import com.odc.backend.dto.ParticipantReponse;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;
import com.odc.backend.service.ServiceComptesParticipants;
import com.odc.backend.service.ServiceParticipant;
import com.odc.backend.service.ServiceParticipant.ResultatInscription;

/**
 * Tests de la couche web des endpoints /participants (US 01), sans base de
 * données : le service est remplacé par un mock. Complète les tests
 * d'intégration ParticipantEndpointsTest (Testcontainers).
 */
@WebMvcTest(ControleurParticipant.class)
class ControleurParticipantTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ServiceParticipant serviceParticipant;
    @MockitoBean
    private ServiceComptesParticipants serviceComptesParticipants;

    @Test
    void inscriptionDUnNouveauCompteRenvoie201AvecLocation() throws Exception {
        when(serviceParticipant.inscrire(any(ParticipantCreationRequete.class))).thenReturn(
                new ResultatInscription(
                        new ParticipantReponse(12L, "Kaboré", "Awa", "awa@exemple.com",
                                StatutCompte.INVITATION_ENVOYEE),
                        true));

        mockMvc.perform(post("/participants")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"nom":"Kaboré","prenom":"Awa","email":"awa@exemple.com",
                         "formationId":3,"statut":"TERMINEE"}
                        """))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/participants/12"))
                .andExpect(jsonPath("$.id").value(12))
                .andExpect(jsonPath("$.statut").value("INVITATION_ENVOYEE"));
    }

    @Test
    void inscriptionDUnParcoursSurCompteExistantRenvoie200() throws Exception {
        when(serviceParticipant.inscrire(any(ParticipantCreationRequete.class))).thenReturn(
                new ResultatInscription(
                        new ParticipantReponse(12L, "Kaboré", "Awa", "awa@exemple.com", StatutCompte.ACTIF),
                        false));

        mockMvc.perform(post("/participants")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"nom":"Kaboré","prenom":"Awa","email":"awa@exemple.com",
                         "formationId":3,"statut":"EN_COURS"}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("ACTIF"));
    }

    @Test
    void inscriptionAvecChampsManquantsOuStatutInvalideRenvoie400() throws Exception {
        mockMvc.perform(post("/participants")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.champs.length()").value(5));

        mockMvc.perform(post("/participants")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"nom":"Kaboré","prenom":"Awa","email":"awa@exemple.com",
                         "formationId":3,"statut":"INCONNU"}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        verifyNoInteractions(serviceParticipant, serviceComptesParticipants);
    }

    @Test
    void inscriptionDansUneFormationInconnueRenvoie404() throws Exception {
        when(serviceParticipant.inscrire(any(ParticipantCreationRequete.class)))
                .thenThrow(new RessourceIntrouvableException("Formation introuvable."));

        mockMvc.perform(post("/participants")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"nom":"Kaboré","prenom":"Awa","email":"awa@exemple.com",
                         "formationId":999,"statut":"TERMINEE"}
                        """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Formation introuvable."));
    }

    @Test
    void changementDeStatutRenvoieLeParticipantMisAJour() throws Exception {
        when(serviceComptesParticipants.changerStatut(12L, StatutCompte.ACTIF))
                .thenReturn(new ParticipantReponse(12L, "Kaboré", "Awa", "awa@exemple.com", StatutCompte.ACTIF));

        mockMvc.perform(patch("/participants/12/statut")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"statut\":\"ACTIF\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(12))
                .andExpect(jsonPath("$.statut").value("ACTIF"));

        verify(serviceComptesParticipants).changerStatut(12L, StatutCompte.ACTIF);
    }

    @Test
    void changementDeStatutSansStatutOuRefuseParLeServiceRenvoie400() throws Exception {
        mockMvc.perform(patch("/participants/12/statut")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.champs[0].champ").value("statut"));

        when(serviceComptesParticipants.changerStatut(12L, StatutCompte.INVITATION_ENVOYEE))
                .thenThrow(new RequeteInvalideException(
                        "Le statut d'un participant doit être ACTIF ou SUSPENDU_INACTIF."));

        mockMvc.perform(patch("/participants/12/statut")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"statut\":\"INVITATION_ENVOYEE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Le statut d'un participant doit être ACTIF ou SUSPENDU_INACTIF."));
    }

    @Test
    void reinitialisationDuMotDePasseRenvoie204() throws Exception {
        mockMvc.perform(post("/participants/12/reinitialisation-mot-de-passe"))
                .andExpect(status().isNoContent());

        verify(serviceComptesParticipants).reinitialiserMotDePasse(12L);
    }

    @Test
    void reinitialisationEtRenvoiSurParticipantInconnuRenvoient404() throws Exception {
        org.mockito.Mockito.doThrow(new RessourceIntrouvableException("Participant introuvable."))
                .when(serviceComptesParticipants).reinitialiserMotDePasse(999L);
        org.mockito.Mockito.doThrow(new RessourceIntrouvableException("Participant introuvable."))
                .when(serviceComptesParticipants).renvoyerInvitation(999L);

        mockMvc.perform(post("/participants/999/reinitialisation-mot-de-passe"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Participant introuvable."));

        mockMvc.perform(post("/participants/999/invitation"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Participant introuvable."));
    }

    @Test
    void renvoiInvitationRenvoie204Ou409() throws Exception {
        mockMvc.perform(post("/participants/12/invitation"))
                .andExpect(status().isNoContent());
        verify(serviceComptesParticipants).renvoyerInvitation(12L);

        org.mockito.Mockito.doThrow(new ConflitException("Impossible de renvoyer l'invitation : compte déjà actif."))
                .when(serviceComptesParticipants).renvoyerInvitation(13L);

        mockMvc.perform(post("/participants/13/invitation"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message").value("Impossible de renvoyer l'invitation : compte déjà actif."));
    }
}
