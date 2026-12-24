package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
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
@AutoConfigureMockMvc(addFilters = false)
@Import(TestcontainersConfiguration.class)
@Transactional
// administrateur connecté pour tous les tests (e-mail comme nom, rôle ADMIN), sauf avis contraire
@WithMockUser(username = "admin@odc.bf", roles = "ADMIN")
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
    void unParticipantRecoit403SurLaGestionDesParticipantsSansRienModifier() throws Exception {
        Formation formation = formation("Développement web");
        long comptesAvant = utilisateurDepot.count();

        mockMvc.perform(post("/participants")
                .contentType(MediaType.APPLICATION_JSON)
                .content(corpsInscription("Kaboré", "Awa", "awa@exemple.com", formation.getId(), "TERMINEE"))
                .with(ConnexionSimulee.participant("awa@exemple.com")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
        mockMvc.perform(get("/participants").with(ConnexionSimulee.participant("awa@exemple.com")))
                .andExpect(status().isForbidden());

        assertThat(utilisateurDepot.count()).isEqualTo(comptesAvant);
        verifyNoInteractions(serviceJeton, serviceEmail);
    }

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

    // ---------- Liste paginée (GET /participants) ----------

    @Test
    void listeDesParticipantsEstPagineeEtFiltreeParFormationEtStatut() throws Exception {
        Formation web = formation("Développement web");
        Formation data = formation("Data analyst");
        Utilisateur awa = participant("awa@exemple.com", StatutCompte.ACTIF);
        Utilisateur moussa = participant("moussa@exemple.com", StatutCompte.INVITATION_ENVOYEE);
        Utilisateur issa = participant("issa@exemple.com", StatutCompte.ACTIF);
        parcours(awa, web);
        parcours(moussa, data);
        parcours(issa, data);
        utilisateurDepot.saveAndFlush(
                new Utilisateur("Traoré", "ODC", "admin@odc.bf", Role.ADMIN, StatutCompte.ACTIF));

        mockMvc.perform(get("/participants"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.content.length()").value(3));

        mockMvc.perform(get("/participants").param("statut", "ACTIF"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        mockMvc.perform(get("/participants").param("formationId", data.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        mockMvc.perform(get("/participants")
                .param("formationId", web.getId().toString())
                .param("statut", "ACTIF"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].email").value("awa@exemple.com"));

        mockMvc.perform(get("/participants").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content.length()").value(2));

        mockMvc.perform(get("/participants").param("size", "500"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(100));
    }

    @Test
    void listeDesParticipantsAvecUnFiltreInvalideRenvoie400() throws Exception {
        mockMvc.perform(get("/participants").param("statut", "INCONNU"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("Le paramètre « statut » a une valeur invalide."));

        mockMvc.perform(get("/participants").param("formationId", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le paramètre « formationId » a une valeur invalide."));
    }

    // ---------- Importation (POST /participants/importation) ----------

    @Test
    void importationDeDeuxCentsLignesEnMoinsDeCinqSecondes() throws Exception {
        Formation web = formation("Développement web");
        when(serviceJeton.creerJeton(any(Utilisateur.class), eq(TypeJeton.ACTIVATION)))
                .thenReturn("jeton-activation");
        long utilisateursAvant = utilisateurDepot.count();
        long parcoursAvant = parcoursDepot.count();

        long debut = System.nanoTime();
        mockMvc.perform(multipart("/participants/importation")
                .file(fichierCsv("participants.csv", csvDeParticipants(web.getIntitule(), 200))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.comptesCrees").value(200))
                .andExpect(jsonPath("$.parcoursAjoutes").value(0))
                .andExpect(jsonPath("$.lignesRefusees.length()").value(0));
        long dureeMs = (System.nanoTime() - debut) / 1_000_000;

        assertThat(dureeMs)
                .as("durée d'importation de 200 lignes (ms)")
                .isLessThan(5000L);
        assertThat(utilisateurDepot.count()).isEqualTo(utilisateursAvant + 200);
        assertThat(parcoursDepot.count()).isEqualTo(parcoursAvant + 200);

        Utilisateur premier = utilisateurDepot.findByEmailIgnoreCase("participant1@exemple.com").orElseThrow();
        assertThat(premier.getStatut()).isEqualTo(StatutCompte.INVITATION_ENVOYEE);
        List<Parcours> parcours = parcoursDuParticipant(premier);
        assertThat(parcours).hasSize(1);
        assertThat(parcours.get(0).getFormation().getId()).isEqualTo(web.getId());
        assertThat(parcours.get(0).getPeriodes()).hasSize(1);
        assertThat(parcours.get(0).getPeriodes().get(0).getVerification())
                .isEqualTo(StatutVerification.VALIDE);
        assertThat(parcours.get(0).getPeriodes().get(0).getStatut())
                .isEqualTo(StatutParcours.EN_COURS);

        verify(serviceJeton, times(200)).creerJeton(any(Utilisateur.class), eq(TypeJeton.ACTIVATION));
        ArgumentCaptor<String> liens = ArgumentCaptor.forClass(String.class);
        verify(serviceEmail, times(200)).envoyerInvitation(any(Utilisateur.class), liens.capture());
        assertThat(liens.getValue())
                .isEqualTo("http://localhost:4200/activation?token=jeton-activation");
    }

    @Test
    void importationDUnFichierProcheDeCinqMoSansErreurMemoireEtEnTempsRaisonnable() throws Exception {
        // Formation au nom long (150 caracteres, limite de la colonne) pour
        // atteindre pres de 5 Mo avec un nombre de comptes raisonnable en test.
        String intituleLong = "Formation " + "a".repeat(140);
        Formation formationLongue = formation(intituleLong);
        when(serviceJeton.creerJeton(any(Utilisateur.class), eq(TypeJeton.ACTIVATION)))
                .thenReturn("jeton-activation");

        String nom = "Nom" + "x".repeat(97);
        String prenom = "Prenom" + "y".repeat(94);
        String finEmail = "." + "z".repeat(215) + "@exemple.com";
        // Marge de 2500 caracteres pour absorber la derniere ligne refusee (~2000)
        // sans depasser 5 Mio.
        int tailleCible = 5 * 1024 * 1024 - 2500;
        StringBuilder contenu = new StringBuilder(tailleCible + 2200);
        contenu.append("nom;prenom;email;formation;statut\n");
        int comptesValides = 5000;
        for (int i = 1; i <= comptesValides; i++) {
            ajouterLigneParticipant(contenu, nom, prenom, emailLong(i, finEmail), intituleLong, "EN_COURS");
            contenu.append('\n');
        }
        int lignesRefusees = 0;
        while (contenu.length() < tailleCible) {
            lignesRefusees++;
            ajouterLigneParticipant(contenu, nom, prenom, emailLong(comptesValides + lignesRefusees, finEmail),
                    intituleLong, "EN_COURS");
            contenu.append(';').append("x".repeat(1400)).append('\n');
        }
        byte[] octets = contenu.toString().getBytes(StandardCharsets.UTF_8);
        assertThat(octets.length)
                .as("taille du fichier d'importation (octets)")
                .isBetween(5_000_000, 5 * 1024 * 1024);
        assertThat(lignesRefusees).isPositive();
        long comptesAvant = utilisateurDepot.count();
        long parcoursAvant = parcoursDepot.count();

        long debut = System.nanoTime();
        mockMvc.perform(multipart("/participants/importation")
                .file(new MockMultipartFile("fichier", "gros-import.csv", "text/csv", octets)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.comptesCrees").value(comptesValides))
                .andExpect(jsonPath("$.parcoursAjoutes").value(0))
                .andExpect(jsonPath("$.lignesRefusees.length()").value(lignesRefusees))
                .andExpect(jsonPath("$.lignesRefusees[0].ligne").value(comptesValides + 2))
                .andExpect(jsonPath("$.lignesRefusees[0].motif").value("La ligne contient trop de colonnes."));
        long dureeMs = (System.nanoTime() - debut) / 1_000_000;

        assertThat(dureeMs)
                .as("durée d'importation d'un fichier de %d lignes (ms)",
                        comptesValides + lignesRefusees)
                .isLessThan(60_000L);
        assertThat(utilisateurDepot.count()).isEqualTo(comptesAvant + comptesValides);
        assertThat(parcoursDepot.count()).isEqualTo(parcoursAvant + comptesValides);
        assertThat(parcoursDepot.findByParticipantIdAndFormationId(
                utilisateurDepot.findByEmailIgnoreCase(emailLong(1, finEmail)).orElseThrow().getId(),
                formationLongue.getId())).isPresent();
    }

    @Test
    void fichierImporteDeuxFoisNeCreeAucunDoublon() throws Exception {
        Formation web = formation("Développement web");
        when(serviceJeton.creerJeton(any(Utilisateur.class), eq(TypeJeton.ACTIVATION)))
                .thenReturn("jeton-activation");
        String csv = "nom;prenom;email;formation;statut\n"
                + "Kaboré;Awa;awa@exemple.com;Développement web;TERMINEE\n"
                + "Traoré;Moussa;moussa@exemple.com;Développement web;EN_COURS\n";

        mockMvc.perform(multipart("/participants/importation").file(fichierCsv("participants.csv", csv)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.comptesCrees").value(2))
                .andExpect(jsonPath("$.parcoursAjoutes").value(0))
                .andExpect(jsonPath("$.lignesRefusees.length()").value(0));

        long utilisateursApresPremier = utilisateurDepot.count();
        long parcoursApresPremier = parcoursDepot.count();

        mockMvc.perform(multipart("/participants/importation").file(fichierCsv("participants.csv", csv)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.comptesCrees").value(0))
                .andExpect(jsonPath("$.parcoursAjoutes").value(0))
                .andExpect(jsonPath("$.lignesRefusees.length()").value(2))
                .andExpect(jsonPath("$.lignesRefusees[0].ligne").value(2))
                .andExpect(jsonPath("$.lignesRefusees[0].motif")
                        .value("Ce participant est déjà inscrit dans cette formation."))
                .andExpect(jsonPath("$.lignesRefusees[1].ligne").value(3));

        assertThat(utilisateurDepot.count()).isEqualTo(utilisateursApresPremier);
        assertThat(parcoursDepot.count()).isEqualTo(parcoursApresPremier);
        verify(serviceJeton, times(2)).creerJeton(any(Utilisateur.class), eq(TypeJeton.ACTIVATION));
        verify(serviceEmail, times(2)).envoyerInvitation(any(Utilisateur.class), anyString());
    }

    @Test
    void importationAjouteUnParcoursAUnParticipantExistantEtRefuseLesConflits() throws Exception {
        Formation web = formation("Développement web");
        Formation data = formation("Data analyst");
        Utilisateur awa = participant("awa@exemple.com", StatutCompte.ACTIF);
        parcours(awa, web);
        utilisateurDepot.saveAndFlush(
                new Utilisateur("Traoré", "ODC", "admin@odc.bf", Role.ADMIN, StatutCompte.ACTIF));
        long utilisateursAvant = utilisateurDepot.count();

        String csv = "nom;prenom;email;formation;statut\n"
                + "Kaboré;Awa;awa@exemple.com;Data analyst;EN_COURS\n"
                + "Traoré;ODC;admin@odc.bf;Data analyst;EN_COURS\n"
                + "Sawadogo;Fatou;fatou@exemple.com;Data analyst;TERMINEE\n";

        mockMvc.perform(multipart("/participants/importation").file(fichierCsv("participants.csv", csv)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.comptesCrees").value(1))
                .andExpect(jsonPath("$.parcoursAjoutes").value(1))
                .andExpect(jsonPath("$.lignesRefusees.length()").value(1))
                .andExpect(jsonPath("$.lignesRefusees[0].ligne").value(3))
                .andExpect(jsonPath("$.lignesRefusees[0].motif")
                        .value("Cette adresse e-mail appartient déjà à un compte administrateur."));

        assertThat(utilisateurDepot.count()).isEqualTo(utilisateursAvant + 1);
        List<Parcours> parcoursAwa = parcoursDuParticipant(awa);
        assertThat(parcoursAwa).hasSize(2);
        assertThat(parcoursAwa).anySatisfy(p -> {
            assertThat(p.getFormation().getId()).isEqualTo(data.getId());
            assertThat(p.getPeriodes().get(0).getStatut()).isEqualTo(StatutParcours.EN_COURS);
            assertThat(p.getPeriodes().get(0).getVerification()).isEqualTo(StatutVerification.VALIDE);
        });
        verify(serviceJeton, times(1)).creerJeton(any(Utilisateur.class), eq(TypeJeton.ACTIVATION));
        verify(serviceEmail, times(1)).envoyerInvitation(any(Utilisateur.class), anyString());

        mockMvc.perform(multipart("/participants/importation").file(fichierCsv("participants.csv",
                "nom;prenom;email;formation;statut\n"
                        + "Kaboré;Awa;awa@exemple.com;Développement web;TERMINEE\n")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.comptesCrees").value(0))
                .andExpect(jsonPath("$.parcoursAjoutes").value(0))
                .andExpect(jsonPath("$.lignesRefusees[0].motif")
                        .value("Ce participant est déjà inscrit dans cette formation."));
        verify(serviceEmail, times(1)).envoyerInvitation(any(Utilisateur.class), anyString());
    }

    @Test
    void importationAvecUnFichierInvalideRenvoie400SansRienEnregistrer() throws Exception {
        formation("Développement web");
        long utilisateursAvant = utilisateurDepot.count();
        long parcoursAvant = parcoursDepot.count();

        mockMvc.perform(multipart("/participants/importation").file(fichierCsv("participants.csv",
                "nom;prenom;email;formation\nKaboré;Awa;awa@exemple.com;Développement web\n")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("L'en-tête du fichier doit être : nom;prenom;email;formation;statut."));

        mockMvc.perform(multipart("/participants/importation")
                .file(fichierCsv("participants.csv", "nom;prenom;email;formation;statut\n")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.comptesCrees").value(0))
                .andExpect(jsonPath("$.lignesRefusees.length()").value(0));

        mockMvc.perform(multipart("/participants/importation")
                .file(new MockMultipartFile("fichier", "participants.csv", "text/csv", new byte[0])))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le fichier est vide."));

        mockMvc.perform(multipart("/participants/importation")
                .file(new MockMultipartFile("fichier", "participants.pdf", "application/pdf",
                        "contenu".getBytes(StandardCharsets.UTF_8))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le fichier doit être au format CSV ou XLSX."));

        mockMvc.perform(multipart("/participants/importation"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le fichier est obligatoire."));

        mockMvc.perform(post("/participants/importation")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value(415));

        assertThat(utilisateurDepot.count()).isEqualTo(utilisateursAvant);
        assertThat(parcoursDepot.count()).isEqualTo(parcoursAvant);
        verifyNoInteractions(serviceJeton, serviceEmail);
    }

    // ---------- Outils ----------

    private static String emailLong(int numero, String finEmail) {
        return "p" + String.format("%06d", numero) + finEmail;
    }

    private static void ajouterLigneParticipant(StringBuilder contenu, String nom, String prenom,
            String email, String formation, String statut) {
        contenu.append(nom).append(';')
                .append(prenom).append(';')
                .append(email).append(';')
                .append(formation).append(';')
                .append(statut);
    }

    private String csvDeParticipants(String intituleFormation, int nombre) {
        StringBuilder contenu = new StringBuilder("nom;prenom;email;formation;statut\n");
        for (int i = 1; i <= nombre; i++) {
            contenu.append("Nom").append(i)
                    .append(";Prenom").append(i)
                    .append(";participant").append(i).append("@exemple.com")
                    .append(';').append(intituleFormation)
                    .append(";EN_COURS\n");
        }
        return contenu.toString();
    }

    private MockMultipartFile fichierCsv(String nom, String contenu) {
        return new MockMultipartFile("fichier", nom, "text/csv", contenu.getBytes(StandardCharsets.UTF_8));
    }

    private Parcours parcours(Utilisateur participant, Formation formation) {
        Parcours parcours = new Parcours(participant, formation);
        parcours.ajouterPeriode(StatutParcours.TERMINEE, null, null, false).valider();
        return parcoursDepot.saveAndFlush(parcours);
    }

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
