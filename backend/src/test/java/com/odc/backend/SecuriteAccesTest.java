package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.securite.ServiceJetonAcces;

/**
 * Droits de chaque groupe d'adresses (tâche 7, cahier des charges section 3.5) :
 * 401 sans jeton, 403 sans le bon rôle, et accès accordé avec le bon rôle.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class SecuriteAccesTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UtilisateurDepot utilisateurDepot;
    @Autowired
    private ServiceJetonAcces serviceJetonAcces;

    // ---------- 401 : toutes les adresses protégées, sans jeton ----------

    @ParameterizedTest(name = "{0} {1} sans jeton : 401")
    @CsvSource({
            // connecté
            "GET, /formations", "GET, /offres/1", "POST, /auth/deconnexion",
            // ADMIN : formations et offres en écriture
            "POST, /formations", "PUT, /formations/1", "DELETE, /formations/1",
            "POST, /offres", "PUT, /offres/1", "PATCH, /offres/1", "PATCH, /offres/1/cloture", "DELETE, /offres/1",
            // ADMIN : participants, statistiques, vérification des périodes
            "GET, /participants", "POST, /participants", "PATCH, /participants/1/statut",
            "POST, /participants/1/invitation", "GET, /statistiques",
            "GET, /periodes", "PATCH, /periodes/1/verification",
            // ADMIN ou propriétaire
            "GET, /periodes/1/attestation",
            // PARTICIPANT
            "GET, /moi/parcours", "DELETE, /moi/periodes/1", "GET, /moi/notifications",
            "PATCH, /moi/parametres-notification", "GET, /moi/favoris", "POST, /moi/favoris/1",
            "GET, /moi/candidatures", "DELETE, /moi/candidatures/1" })
    void sansJetonLaReponseEst401(String methode, String adresse) throws Exception {
        mockMvc.perform(request(HttpMethod.valueOf(methode), adresse))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    // ---------- 403 : adresses ADMIN appelées par un participant ----------

    @ParameterizedTest(name = "{0} {1} par un participant : 403")
    @CsvSource({
            "POST, /formations", "PUT, /formations/1", "DELETE, /formations/1",
            "POST, /offres", "PUT, /offres/1", "PATCH, /offres/1", "PATCH, /offres/1/cloture", "DELETE, /offres/1",
            "GET, /participants", "POST, /participants", "PATCH, /participants/1/statut",
            "POST, /participants/1/reinitialisation-mot-de-passe", "POST, /participants/1/invitation",
            "GET, /statistiques", "GET, /periodes", "PATCH, /periodes/1/verification" })
    void unParticipantSurUneAdresseAdminRecoit403(String methode, String adresse) throws Exception {
        String jeton = jeton("awa@exemple.com", Role.PARTICIPANT);

        mockMvc.perform(request(HttpMethod.valueOf(methode), adresse).header(HttpHeaders.AUTHORIZATION, jeton))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
    }

    // ---------- 403 : espace du participant appelé par un administrateur ----------

    @ParameterizedTest(name = "{0} {1} par un administrateur : 403")
    @CsvSource({
            "GET, /moi/parcours", "DELETE, /moi/periodes/1", "GET, /moi/notifications",
            "GET, /moi/parametres-notification", "PATCH, /moi/parametres-notification",
            "GET, /moi/favoris", "POST, /moi/favoris/1", "DELETE, /moi/favoris/1",
            "GET, /moi/candidatures", "POST, /moi/candidatures/1", "DELETE, /moi/candidatures/1" })
    void unAdministrateurSurLEspaceParticipantRecoit403(String methode, String adresse) throws Exception {
        String jeton = jeton("admin@odc.bf", Role.ADMIN);

        mockMvc.perform(request(HttpMethod.valueOf(methode), adresse).header(HttpHeaders.AUTHORIZATION, jeton))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
    }

    // ---------- Accès accordé avec le bon rôle ----------

    @Test
    void unParticipantLitLesFormationsEtLesOffres() throws Exception {
        String jeton = jeton("awa@exemple.com", Role.PARTICIPANT);

        mockMvc.perform(get("/formations").header(HttpHeaders.AUTHORIZATION, jeton))
                .andExpect(status().isOk());
        // Pas encore d'endpoint de lecture des offres : la sécurité laisse passer (404 et non 401 ou 403)
        assertThat(statut(get("/offres/1").header(HttpHeaders.AUTHORIZATION, jeton))).isNotIn(401, 403);
    }

    @Test
    void unAdministrateurCreeUneFormation() throws Exception {
        String jeton = jeton("admin@odc.bf", Role.ADMIN);

        mockMvc.perform(post("/formations").header(HttpHeaders.AUTHORIZATION, jeton)
                .contentType(MediaType.APPLICATION_JSON).content("{\"intitule\":\"Cybersécurité\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void unAdministrateurAccedeAuxParticipantsEtAuxPeriodes() throws Exception {
        String jeton = jeton("admin@odc.bf", Role.ADMIN);

        mockMvc.perform(get("/participants").header(HttpHeaders.AUTHORIZATION, jeton))
                .andExpect(status().isOk());
        mockMvc.perform(get("/periodes").header(HttpHeaders.AUTHORIZATION, jeton))
                .andExpect(status().isOk());
    }

    @Test
    void lAttestationEstControleeParLeServiceEtNonParLAdresse() throws Exception {
        String jeton = jeton("awa@exemple.com", Role.PARTICIPANT);

        // Le participant passe la sécurité ; ServiceAttestations répond 404 pour une période inconnue
        mockMvc.perform(get("/periodes/999999/attestation").header(HttpHeaders.AUTHORIZATION, jeton))
                .andExpect(status().isNotFound());
    }

    @Test
    void unParticipantAccedeASonEspace() throws Exception {
        String jeton = jeton("awa@exemple.com", Role.PARTICIPANT);

        mockMvc.perform(get("/moi/favoris").header(HttpHeaders.AUTHORIZATION, jeton))
                .andExpect(status().isOk());
        mockMvc.perform(get("/moi/parcours").header(HttpHeaders.AUTHORIZATION, jeton))
                .andExpect(status().isOk());
    }

    @Test
    void unUtilisateurConnecteSeDeconnecte() throws Exception {
        String jeton = jeton("awa@exemple.com", Role.PARTICIPANT);

        mockMvc.perform(post("/auth/deconnexion").header(HttpHeaders.AUTHORIZATION, jeton))
                .andExpect(status().isNoContent());
    }

    @ParameterizedTest(name = "{0} sans jeton : la sécurité laisse passer")
    @CsvSource({ "/auth/connexion", "/auth/activation", "/auth/renouvellement",
            "/auth/mot-de-passe-oublie", "/auth/nouveau-mot-de-passe" })
    void lesAdressesDAuthentificationSontPubliques(String adresse) throws Exception {
        // La requête arrive au contrôleur : 400 (champs vides) ou, pour le renouvellement
        // sans cookie, le 401 métier « session expirée », jamais le 401 de Spring Security.
        String reponse = mockMvc.perform(post(adresse).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andReturn().getResponse().getContentAsString();
        assertThat(reponse).doesNotContain("jeton d'accès absent").doesNotContain("Accès refusé");
    }

    private int statut(RequestBuilder requete) throws Exception {
        return mockMvc.perform(requete).andReturn().getResponse().getStatus();
    }

    /** Crée le compte en base et renvoie l'en-tête "Bearer ..." de son jeton d'accès. */
    private String jeton(String email, Role role) {
        Utilisateur utilisateur = utilisateurDepot.findByEmailIgnoreCase(email).orElseGet(() -> utilisateurDepot
                .saveAndFlush(new Utilisateur("Kaboré", "Awa", email, role, StatutCompte.ACTIF)));
        return "Bearer " + serviceJetonAcces.creer(utilisateur);
    }
}
