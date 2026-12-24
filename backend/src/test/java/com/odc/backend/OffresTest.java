package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.OffreDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Offre;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.StatutOffre;
import com.odc.backend.entite.TypeOffre;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.service.OffrePublieeEvenement;

/** Vérifie les endpoints de publication et de gestion avec PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Import(TestcontainersConfiguration.class)
@RecordApplicationEvents
@Transactional
class OffresTest {

    @Autowired
    private MockMvc mockMvc;

    /** Utilisateur ajouté à chaque requête ; aucun tant que connecter(...) n'est pas appelé. */
    private RequestPostProcessor utilisateurConnecte = requete -> requete;
    @Autowired
    private FormationDepot formationDepot;
    @Autowired
    private OffreDepot offreDepot;
    @Autowired
    private UtilisateurDepot utilisateurDepot;
    @Autowired
    private ApplicationEvents applicationEvents;

    @AfterEach
    void nettoyerSecurite() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void creeUneOffreEtPublieSonEvenement() throws Exception {
        Formation formation = formationDepot.save(new Formation("Développement web"));
        Utilisateur administrateur = administrateur("creation");

        mockMvc.perform(requeteCreation(demande(formation.getId()), administrateur).with(utilisateurConnecte))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.titre").value("Stage Java"))
                .andExpect(jsonPath("$.typeContrat").value("STAGE"));

        Offre creee = offreDepot.findAll().get(0);
        assertThat(creee.getFormations()).extracting(Formation::getId).containsExactly(formation.getId());
        assertThat(creee.getAuteur().getEmail()).isEqualTo(administrateur.getEmail());
        assertThat(applicationEvents.stream(OffrePublieeEvenement.class))
                .extracting(OffrePublieeEvenement::offreId)
                .containsExactly(creee.getId());
    }

    @Test
    void refuseUneCreationQuandUnChampObligatoireManque() throws Exception {
        Formation formation = formationDepot.save(new Formation("Développement web"));
        Utilisateur administrateur = administrateur("champ-manquant");
        String contenu = """
                {
                  "organisation": "Orange",
                  "typeContrat": "STAGE",
                  "description": "Description",
                  "competencesRequises": "Java",
                  "contactCandidature": "rh@exemple.com",
                  "formationsIds": [%d]
                }
                """.formatted(formation.getId());

        mockMvc.perform(requeteCreation(contenu, administrateur).with(utilisateurConnecte))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.champs[0].champ").exists());
    }

    @Test
    void refuseUneFormationCibleeInexistante() throws Exception {
        Utilisateur administrateur = administrateur("formation-inconnue");

        mockMvc.perform(requeteCreation(demande(999_999L), administrateur).with(utilisateurConnecte))
                .andExpect(status().isBadRequest());
    }

    @Test
    void refuseUneDateLimiteDejaDepassee() throws Exception {
        Formation formation = formationDepot.save(new Formation("Développement web"));
        Utilisateur administrateur = administrateur("date-depassee");
        String contenu = """
                {
                  "titre":"Stage Java",
                  "organisation":"Orange",
                  "typeContrat":"STAGE",
                  "description":"Description",
                  "competencesRequises":"Java",
                  "contactCandidature":"rh@exemple.com",
                  "dateLimite":"%s",
                  "formationsIds":[%d]
                }
                """.formatted(LocalDateTime.now().minusDays(1), formation.getId());

        mockMvc.perform(requeteCreation(contenu, administrateur).with(utilisateurConnecte))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.champs[0].champ").value("dateLimite"));
    }

    @Test
    void remplacementCompletMetAJourLesChampsDeOffre() throws Exception {
        Formation initiale = formationDepot.save(new Formation("Initiale"));
        Formation nouvelle = formationDepot.save(new Formation("Nouvelle"));
        Offre offre = offreDepot.saveAndFlush(offre("Stage Java", initiale));
        String dateLimite = LocalDateTime.now().plusDays(10).toString();
        connecterAdministrateur();
        String remplacement = """
                {
                  "titre":"Emploi Java",
                  "organisation":"Orange",
                  "typeContrat":"EMPLOI",
                  "description":"Nouvelle description",
                  "competencesRequises":"Java et Spring",
                  "contactCandidature":"https://exemple.com/candidature",
                  "dateLimite":"%s",
                  "formationsIds":[%d]
                }
                """.formatted(dateLimite, nouvelle.getId());

        mockMvc.perform(put("/offres/{id}", offre.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(remplacement).with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.titre").value("Emploi Java"))
                .andExpect(jsonPath("$.typeContrat").value("EMPLOI"));

        Offre modifiee = offreDepot.findById(offre.getId()).orElseThrow();
        assertThat(modifiee.getDescription()).isEqualTo("Nouvelle description");
        assertThat(modifiee.getFormations()).extracting(Formation::getId).containsExactly(nouvelle.getId());
    }

    @Test
    void modificationPartielleNeChangeQueLesChampsEnvoyes() throws Exception {
        Formation formation = formationDepot.save(new Formation("Développement web"));
        Offre offre = offreDepot.saveAndFlush(offre("Stage Java", formation));

        connecterAdministrateur();
        mockMvc.perform(patch("/offres/{id}", offre.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"titre":"Stage Kotlin"}
                                """).with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.titre").value("Stage Kotlin"))
                .andExpect(jsonPath("$.organisation").value("Orange"));

        Offre modifiee = offreDepot.findById(offre.getId()).orElseThrow();
        assertThat(modifiee.getTitre()).isEqualTo("Stage Kotlin");
        assertThat(modifiee.getDescription()).isEqualTo("Description initiale");
    }

    @Test
    void offreInconnueRetourne404() throws Exception {
        connecterAdministrateur();
        mockMvc.perform(patch("/offres/{id}/cloture", 999_999L).with(utilisateurConnecte))
                .andExpect(status().isNotFound());
    }

    @Test
    void clotureUneOffre() throws Exception {
        Formation formation = formationDepot.save(new Formation("Développement web"));
        Offre offre = offreDepot.saveAndFlush(offre("Stage Java", formation));
        connecterAdministrateur();

        mockMvc.perform(patch("/offres/{id}/cloture", offre.getId()).with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("CLOTUREE"));

        assertThat(offreDepot.findById(offre.getId()).orElseThrow().getStatut())
                .isEqualTo(StatutOffre.CLOTUREE);
    }

    @Test
    void supprimeUneOffre() throws Exception {
        Formation formation = formationDepot.save(new Formation("Développement web"));
        Offre offre = offreDepot.saveAndFlush(offre("Stage Java", formation));
        connecterAdministrateur();

        mockMvc.perform(delete("/offres/{id}", offre.getId()).with(utilisateurConnecte))
                .andExpect(status().isNoContent());

        assertThat(offreDepot.findById(offre.getId())).isEmpty();
    }

    @Test
    void refuseUnChampTexteTropLong() throws Exception {
        Formation formation = formationDepot.save(new Formation("Développement web"));
        Utilisateur administrateur = administrateur("champ-long");
        String contenu = demande(formation.getId()).replace("Description", "a".repeat(10_001));

        mockMvc.perform(requeteCreation(contenu, administrateur).with(utilisateurConnecte))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.champs[0].champ").value("description"));
    }

    @Test
    void refusePublicationParUnParticipant() throws Exception {
        Formation formation = formationDepot.save(new Formation("Développement web"));
        connecter("participant@exemple.com", "ROLE_PARTICIPANT");

        mockMvc.perform(requeteCreation(demande(formation.getId()), null).with(utilisateurConnecte))
                .andExpect(status().isForbidden());
    }

    private void connecterAdministrateur() {
        Utilisateur administrateur = utilisateurDepot.saveAndFlush(new Utilisateur(
                "Test", "Admin", "admin-connecte@exemple.com", Role.ADMIN, StatutCompte.ACTIF));
        connecter(administrateur.getEmail(), "ROLE_ADMIN");
    }

    /**
     * Connecte cet utilisateur pour les requêtes suivantes, comme le filtre JWT :
     * e-mail comme nom, rôle ROLE_ADMIN ou ROLE_PARTICIPANT.
     */
    private void connecter(String email, String role) {
        utilisateurConnecte = ConnexionSimulee.connecte(email, Role.valueOf(role.replace("ROLE_", "")));
    }

    private MockHttpServletRequestBuilder requeteCreation(String contenu, Utilisateur administrateur) {
        if (administrateur != null) {
            connecter(administrateur.getEmail(), "ROLE_ADMIN");
        }
        return post("/offres")
                .contentType(MediaType.APPLICATION_JSON)
                .content(contenu);
    }

    private String demande(Long formationId) {
        return """
                {
                  "titre":"Stage Java",
                  "organisation":"Orange",
                  "typeContrat":"STAGE",
                  "description":"Description",
                  "competencesRequises":"Java",
                  "contactCandidature":"rh@exemple.com",
                  "formationsIds":[%d]
                }
                """.formatted(formationId);
    }

    private Utilisateur administrateur(String suffixe) {
        return utilisateurDepot.saveAndFlush(new Utilisateur(
                "Test",
                "Admin",
                "admin-" + suffixe + "@exemple.com",
                Role.ADMIN,
                StatutCompte.ACTIF));
    }

    private Offre offre(String titre, Formation formation) {
        Utilisateur auteur = administrateur("offre-" + titre.replace(" ", "-"));
        Offre offre = new Offre(
                titre,
                "Orange",
                TypeOffre.STAGE,
                "Description initiale",
                "Java",
                "rh@exemple.com",
                auteur);
        offre.getFormations().add(formation);
        return offre;
    }
}
