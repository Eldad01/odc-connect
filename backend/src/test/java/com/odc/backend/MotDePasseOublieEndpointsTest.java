package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.service.ServiceEmail;

import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;

/**
 * Mot de passe oublié (tâche 5, US 07, RG 10) avec PostgreSQL. ServiceEmail
 * est remplacé par un mock pour lire le lien envoyé.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class MotDePasseOublieEndpointsTest {

    private static final String ANCIEN = "AncienMotDePasse";
    private static final String NOUVEAU = "NouveauMotDePasse";
    private static final String MESSAGE = "Si cette adresse correspond à un compte actif, un lien pour créer "
            + "un nouveau mot de passe vient d'y être envoyé. Il est valable une heure.";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UtilisateurDepot utilisateurDepot;
    @Autowired
    private PasswordEncoder encodeurMotDePasse;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private EntityManager entityManager;

    @MockitoBean
    private ServiceEmail serviceEmail;

    // ---------- Critère 1 : seul un compte actif peut l'utiliser ----------

    @Test
    void unCompteActifRecoitUnLienVersLaPageNouveauMotDePasse() throws Exception {
        Utilisateur awa = compte("awa@exemple.com", StatutCompte.ACTIF);

        mockMvc.perform(demande("awa@exemple.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value(MESSAGE));

        assertThat(lienEnvoye(awa)).startsWith("http://localhost:4200/nouveau-mot-de-passe?token=");
    }

    @Test
    void unCompteNonActifNeRecoitRien() throws Exception {
        compte("suspendu@exemple.com", StatutCompte.SUSPENDU_INACTIF);
        compte("invite@exemple.com", StatutCompte.INVITATION_ENVOYEE);

        mockMvc.perform(demande("suspendu@exemple.com")).andExpect(status().isOk());
        mockMvc.perform(demande("invite@exemple.com")).andExpect(status().isOk());

        verify(serviceEmail, never()).envoyerMotDePasseOublie(any(), any());
    }

    // ---------- Critère 2 : lien unique, valable une heure, utilisable une fois ----------

    @Test
    void leLienExpireDansUneHeure() throws Exception {
        Utilisateur awa = compte("awa@exemple.com", StatutCompte.ACTIF);

        mockMvc.perform(demande("awa@exemple.com")).andExpect(status().isOk());

        LocalDateTime expiration = jdbc.queryForObject(
                "select date_expiration from jeton where utilisateur_id = ? and type = 'REINITIALISATION'",
                LocalDateTime.class, awa.getId());
        assertThat(expiration).isCloseTo(LocalDateTime.now().plusHours(1), within(1, ChronoUnit.MINUTES));
    }

    @Test
    void leNouveauMotDePasseRemplaceLAncienEtLeLienNeSertQuUneFois() throws Exception {
        Utilisateur awa = compte("awa@exemple.com", StatutCompte.ACTIF);
        mockMvc.perform(demande("awa@exemple.com"));
        String jeton = jetonDuLien(lienEnvoye(awa));

        mockMvc.perform(nouveauMotDePasse(jeton, NOUVEAU))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value(
                        "Votre mot de passe a été modifié. Vous pouvez maintenant vous connecter."));

        mockMvc.perform(connexion("awa@exemple.com", NOUVEAU)).andExpect(status().isOk());
        mockMvc.perform(connexion("awa@exemple.com", ANCIEN)).andExpect(status().isUnauthorized());
        mockMvc.perform(nouveauMotDePasse(jeton, "EncoreUnAutre1"))
                .andExpect(status().isGone());
    }

    @Test
    void unLienDePlusDUneHeureDonne410() throws Exception {
        Utilisateur awa = compte("awa@exemple.com", StatutCompte.ACTIF);
        mockMvc.perform(demande("awa@exemple.com"));
        String jeton = jetonDuLien(lienEnvoye(awa));
        jdbc.update("update jeton set date_expiration = now() - interval '1 minute' where utilisateur_id = ?",
                awa.getId());
        entityManager.clear();

        mockMvc.perform(nouveauMotDePasse(jeton, NOUVEAU))
                .andExpect(status().isGone());
    }

    @Test
    void leChangementDeMotDePasseFermeLesSessionsOuvertes() throws Exception {
        Utilisateur awa = compte("awa@exemple.com", StatutCompte.ACTIF);
        Cookie session = mockMvc.perform(connexion("awa@exemple.com", ANCIEN))
                .andReturn().getResponse().getCookie("jeton_renouvellement");
        mockMvc.perform(demande("awa@exemple.com"));

        mockMvc.perform(nouveauMotDePasse(jetonDuLien(lienEnvoye(awa)), NOUVEAU))
                .andExpect(status().isOk());

        mockMvc.perform(post("/auth/renouvellement").cookie(session))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void unNouveauMotDePasseTropCourtDonne400() throws Exception {
        Utilisateur awa = compte("awa@exemple.com", StatutCompte.ACTIF);
        mockMvc.perform(demande("awa@exemple.com"));

        mockMvc.perform(nouveauMotDePasse(jetonDuLien(lienEnvoye(awa)), "court"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.champs[0].champ").value("motDePasse"));
    }

    // ---------- Critère 3 : réponse identique, adresse inscrite ou non ----------

    @Test
    void laReponseEstIdentiqueQueLAdresseSoitInscriteOuNon() throws Exception {
        compte("awa@exemple.com", StatutCompte.ACTIF);

        MvcResult inscrite = mockMvc.perform(demande("awa@exemple.com")).andReturn();
        MvcResult inconnue = mockMvc.perform(demande("personne@exemple.com")).andReturn();

        assertThat(inconnue.getResponse().getStatus()).isEqualTo(inscrite.getResponse().getStatus()).isEqualTo(200);
        assertThat(inconnue.getResponse().getContentAsString())
                .isEqualTo(inscrite.getResponse().getContentAsString());
    }

    // ---------- RG 10 : 3 demandes par heure au maximum ----------

    @Test
    void auDelaDe3DemandesDansLHeureAucunEmailNEstEnvoye() throws Exception {
        Utilisateur awa = compte("awa@exemple.com", StatutCompte.ACTIF);

        for (int i = 0; i < 4; i++) {
            mockMvc.perform(demande("awa@exemple.com"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.message").value(MESSAGE));
        }

        verify(serviceEmail, times(3)).envoyerMotDePasseOublie(argThat(u -> awa.getId().equals(u.getId())), any());
    }

    private String lienEnvoye(Utilisateur utilisateur) {
        ArgumentCaptor<String> lien = ArgumentCaptor.forClass(String.class);
        verify(serviceEmail, atLeastOnce()).envoyerMotDePasseOublie(
                argThat(u -> utilisateur.getId().equals(u.getId())), lien.capture());
        return lien.getValue();
    }

    private static String jetonDuLien(String lien) {
        return lien.substring(lien.indexOf("token=") + "token=".length());
    }

    private RequestBuilder demande(String email) {
        return post("/auth/mot-de-passe-oublie").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\"}");
    }

    private RequestBuilder nouveauMotDePasse(String jeton, String motDePasse) {
        return post("/auth/nouveau-mot-de-passe").contentType(MediaType.APPLICATION_JSON)
                .content("{\"jeton\":\"" + jeton + "\",\"motDePasse\":\"" + motDePasse + "\"}");
    }

    private RequestBuilder connexion(String email, String motDePasse) {
        return post("/auth/connexion").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"motDePasse\":\"" + motDePasse + "\"}");
    }

    private Utilisateur compte(String email, StatutCompte statut) {
        Utilisateur utilisateur = new Utilisateur("Kaboré", "Awa", email, Role.PARTICIPANT, statut);
        if (statut != StatutCompte.INVITATION_ENVOYEE) {
            utilisateur.setMotDePasse(encodeurMotDePasse.encode(ANCIEN));
        }
        return utilisateurDepot.saveAndFlush(utilisateur);
    }
}
