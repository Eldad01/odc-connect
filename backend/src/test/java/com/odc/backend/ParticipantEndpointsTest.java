package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.ParcoursDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Parcours;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.StatutParcours;
import com.odc.backend.entite.StatutVerification;
import com.odc.backend.entite.TypeJeton;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.service.ServiceEmail;
import com.odc.backend.service.ServiceJeton;

/**
 * Tests d'intégration des endpoints /participants (US 01) sur une vraie base PostgreSQL.
 * Les contrats ServiceJeton et ServiceEmail sont remplacés par des mocks pour vérifier
 * les jetons créés et les liens envoyés.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class ParticipantEndpointsTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UtilisateurDepot utilisateurDepot;
    @Autowired
    private FormationDepot formationDepot;
    @Autowired
    private ParcoursDepot parcoursDepot;

    @MockitoBean
    private ServiceJeton serviceJeton;
    @MockitoBean
    private ServiceEmail serviceEmail;

    // ---------- Inscription (étape 0 : adaptation à la migration V2) ----------

    @Test
    void inscriptionCreeUnCompteUnParcoursEtUnePremierePeriodeValidee() throws Exception {
        Formation formation = formation("Développement web");
        when(serviceJeton.creerJeton(argThat(u -> "awa@exemple.com".equals(u.getEmail())),
                eq(TypeJeton.ACTIVATION))).thenReturn("jeton-activation");

        mockMvc.perform(post("/participants")
                .contentType(MediaType.APPLICATION_JSON)
                .content(corpsInscription("Kaboré", "Awa", "Awa@Exemple.COM", formation.getId(), "TERMINEE")))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", startsWith("/participants/")))
                .andExpect(jsonPath("$.nom").value("Kaboré"))
                .andExpect(jsonPath("$.prenom").value("Awa"))
                .andExpect(jsonPath("$.email").value("awa@exemple.com"))
                .andExpect(jsonPath("$.statut").value("INVITATION_ENVOYEE"));

        Utilisateur cree = utilisateurDepot.findByEmailIgnoreCase("awa@exemple.com").orElseThrow();
        assertThat(cree.getRole()).isEqualTo(Role.PARTICIPANT);
        assertThat(cree.getMotDePasse()).isNull();

        Parcours parcours = parcoursDuParticipant(cree).get(0);
        assertThat(parcours.getFormation().getId()).isEqualTo(formation.getId());
        assertThat(parcours.getPeriodes()).hasSize(1);
        assertThat(parcours.getPeriodes().get(0).getStatut()).isEqualTo(StatutParcours.TERMINEE);
        assertThat(parcours.getPeriodes().get(0).getVerification()).isEqualTo(StatutVerification.VALIDE);
        assertThat(parcours.getPeriodes().get(0).getDateDebut()).isNull();

        ArgumentCaptor<String> lien = ArgumentCaptor.forClass(String.class);
        verify(serviceEmail).envoyerInvitation(
                argThat(u -> cree.getId().equals(u.getId())), lien.capture());
        assertThat(lien.getValue()).isEqualTo("http://localhost:4200/activation?token=jeton-activation");
    }

    @Test
    void adresseConnueDansUneNouvelleFormationRecoitUnParcoursSansNouveauCompte() throws Exception {
        Utilisateur existant = participant("awa@exemple.com", StatutCompte.ACTIF);
        Formation formation = formation("Data analyst");
        long comptesAvant = utilisateurDepot.count();

        mockMvc.perform(post("/participants")
                .contentType(MediaType.APPLICATION_JSON)
                .content(corpsInscription("Kaboré", "Awa", "awa@exemple.com", formation.getId(), "EN_COURS")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(existant.getId()))
                .andExpect(jsonPath("$.statut").value("ACTIF"));

        assertThat(utilisateurDepot.count()).isEqualTo(comptesAvant);
        List<Parcours> parcours = parcoursDuParticipant(existant);
        assertThat(parcours).hasSize(1);
        assertThat(parcours.get(0).getFormation().getId()).isEqualTo(formation.getId());
        assertThat(parcours.get(0).getPeriodes().get(0).getStatut()).isEqualTo(StatutParcours.EN_COURS);
        assertThat(parcours.get(0).getPeriodes().get(0).getVerification()).isEqualTo(StatutVerification.VALIDE);
        verifyNoInteractions(serviceJeton, serviceEmail);
    }

    @Test
    void adresseDejaInscriteDansLaMemeFormationRenvoie409() throws Exception {
        Utilisateur existant = participant("awa@exemple.com", StatutCompte.ACTIF);
        Formation formation = formation("Développement web");
        Parcours parcours = new Parcours(existant, formation);
        parcours.ajouterPeriode(StatutParcours.TERMINEE, null, null, false).valider();
        parcoursDepot.saveAndFlush(parcours);

        mockMvc.perform(post("/participants")
                .contentType(MediaType.APPLICATION_JSON)
                .content(corpsInscription("Kaboré", "Awa", "awa@exemple.com", formation.getId(), "TERMINEE")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message").value("Ce participant est déjà inscrit dans cette formation."));

        assertThat(parcoursDuParticipant(existant)).hasSize(1);
        verifyNoInteractions(serviceJeton, serviceEmail);
    }

    @Test
    void inscriptionAvecChampsManquantsRenvoie400AvecLesCinqChamps() throws Exception {
        mockMvc.perform(post("/participants")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.champs.length()").value(5));
        verifyNoInteractions(serviceJeton, serviceEmail);
    }

    @Test
    void inscriptionDansUneFormationInconnueRenvoie404() throws Exception {
        mockMvc.perform(post("/participants")
                .contentType(MediaType.APPLICATION_JSON)
                .content(corpsInscription("Kaboré", "Awa", "awa@exemple.com", 999999L, "TERMINEE")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Formation introuvable."));
    }

    // ---------- Changement de statut ----------

    @Test
    void changementDeStatutPasseLeCompteAactifSansToucherAuxJetons() throws Exception {
        Utilisateur awa = participant("awa@exemple.com", StatutCompte.INVITATION_ENVOYEE);

        mockMvc.perform(patch("/participants/{id}/statut", awa.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"statut\":\"ACTIF\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(awa.getId()))
                .andExpect(jsonPath("$.statut").value("ACTIF"));

        verifyNoInteractions(serviceJeton, serviceEmail);
    }

    @Test
    void suspensionInvalideLesJetonsDeRafraichissementDuParticipant() throws Exception {
        Utilisateur awa = participant("awa@exemple.com", StatutCompte.ACTIF);

        mockMvc.perform(patch("/participants/{id}/statut", awa.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"statut\":\"SUSPENDU_INACTIF\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("SUSPENDU_INACTIF"));

        verify(serviceJeton).invaliderJetons(
                argThat(u -> awa.getId().equals(u.getId())), eq(TypeJeton.RAFRAICHISSEMENT));
        verifyNoInteractions(serviceEmail);
    }

    @Test
    void changementDeStatutRefuseInvitationEnvoyeeEtStatutAbsent() throws Exception {
        Utilisateur awa = participant("awa@exemple.com", StatutCompte.INVITATION_ENVOYEE);

        mockMvc.perform(patch("/participants/{id}/statut", awa.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"statut\":\"INVITATION_ENVOYEE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Le statut d'un participant doit être ACTIF ou SUSPENDU_INACTIF."));

        mockMvc.perform(patch("/participants/{id}/statut", awa.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.champs[0].champ").value("statut"))
                .andExpect(jsonPath("$.champs[0].message").value("Le statut est obligatoire."));
    }

    @Test
    void changementDeStatutSurParticipantInconnuOuAdministrateurRenvoie404() throws Exception {
        Utilisateur admin = utilisateurDepot.saveAndFlush(
                new Utilisateur("Traoré", "ODC", "admin@odc.bf", Role.ADMIN, StatutCompte.ACTIF));

        mockMvc.perform(patch("/participants/{id}/statut", 999999L)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"statut\":\"ACTIF\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Participant introuvable."));

        mockMvc.perform(patch("/participants/{id}/statut", admin.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"statut\":\"ACTIF\"}"))
                .andExpect(status().isNotFound());

        verifyNoInteractions(serviceJeton, serviceEmail);
    }

    // ---------- Réinitialisation du mot de passe par l'administrateur ----------

    @Test
    void reinitialisationEnvoieUnLienDeMotDePasseAuParticipant() throws Exception {
        Utilisateur awa = participant("awa@exemple.com", StatutCompte.ACTIF);
        when(serviceJeton.creerJeton(argThat(u -> awa.getId().equals(u.getId())),
                eq(TypeJeton.REINITIALISATION))).thenReturn("jeton-reset");

        mockMvc.perform(post("/participants/{id}/reinitialisation-mot-de-passe", awa.getId()))
                .andExpect(status().isNoContent());

        verify(serviceJeton).invaliderJetons(
                argThat(u -> awa.getId().equals(u.getId())), eq(TypeJeton.REINITIALISATION));
        ArgumentCaptor<String> lien = ArgumentCaptor.forClass(String.class);
        verify(serviceEmail).envoyerReinitialisationParAdministrateur(
                argThat(u -> awa.getId().equals(u.getId())), lien.capture());
        assertThat(lien.getValue())
                .isEqualTo("http://localhost:4200/nouveau-mot-de-passe?token=jeton-reset");
    }

    @Test
    void reinitialisationSurParticipantInconnuRenvoie404() throws Exception {
        mockMvc.perform(post("/participants/{id}/reinitialisation-mot-de-passe", 999999L))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Participant introuvable."));
        verifyNoInteractions(serviceJeton, serviceEmail);
    }

    // ---------- Renvoi de l'invitation (point P 2) ----------

    @Test
    void renvoiInvitationEnvoieUnNouveauLienEtInvalideLesAnciensJetons() throws Exception {
        Utilisateur awa = participant("awa@exemple.com", StatutCompte.INVITATION_ENVOYEE);
        when(serviceJeton.creerJeton(argThat(u -> awa.getId().equals(u.getId())),
                eq(TypeJeton.ACTIVATION))).thenReturn("jeton-activation");

        mockMvc.perform(post("/participants/{id}/invitation", awa.getId()))
                .andExpect(status().isNoContent());

        verify(serviceJeton).invaliderJetons(
                argThat(u -> awa.getId().equals(u.getId())), eq(TypeJeton.ACTIVATION));
        ArgumentCaptor<String> lien = ArgumentCaptor.forClass(String.class);
        verify(serviceEmail).envoyerInvitation(
                argThat(u -> awa.getId().equals(u.getId())), lien.capture());
        assertThat(lien.getValue()).isEqualTo("http://localhost:4200/activation?token=jeton-activation");
    }

    @Test
    void renvoiInvitationRefusePourUnCompteActifOuSuspendu() throws Exception {
        Utilisateur actif = participant("actif@exemple.com", StatutCompte.ACTIF);
        Utilisateur suspendu = participant("suspendu@exemple.com", StatutCompte.SUSPENDU_INACTIF);

        mockMvc.perform(post("/participants/{id}/invitation", actif.getId()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409));

        mockMvc.perform(post("/participants/{id}/invitation", suspendu.getId()))
                .andExpect(status().isConflict());

        verifyNoInteractions(serviceJeton, serviceEmail);
    }

    @Test
    void renvoiInvitationSurParticipantInconnuRenvoie404() throws Exception {
        mockMvc.perform(post("/participants/{id}/invitation", 999999L))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Participant introuvable."));
        verifyNoInteractions(serviceJeton, serviceEmail);
    }

    // ---------- Outils ----------

    private Formation formation(String intitule) {
        return formationDepot.saveAndFlush(new Formation(intitule));
    }

    private Utilisateur participant(String email, StatutCompte statut) {
        return utilisateurDepot.saveAndFlush(
                new Utilisateur("Kaboré", "Awa", email, Role.PARTICIPANT, statut));
    }

    private List<Parcours> parcoursDuParticipant(Utilisateur participant) {
        return parcoursDepot.findAll().stream()
                .filter(p -> p.getParticipant().getId().equals(participant.getId()))
                .toList();
    }

    private String corpsInscription(String nom, String prenom, String email, Long formationId, String statut) {
        return """
                {"nom":"%s","prenom":"%s","email":"%s","formationId":%d,"statut":"%s"}
                """.formatted(nom, prenom, email, formationId, statut);
    }
}
