package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.configuration.ConfigurationCacheOffres;
import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.OffreDepot;
import com.odc.backend.depot.ParcoursDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Offre;
import com.odc.backend.entite.Parcours;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.StatutOffre;
import com.odc.backend.entite.StatutParcours;
import com.odc.backend.entite.TypeOffre;
import com.odc.backend.entite.Utilisateur;

import jakarta.persistence.EntityManager;

/**
 * Tests d'intégration de la consultation, du filtrage et de la recherche
 * (US 02, US 03, US 06, RG 06, RG 09, RG 14).
 */
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Import(TestcontainersConfiguration.class)
@Transactional
class OffresConsultationTest {

    @Autowired
    private MockMvc mockMvc;

    /** Utilisateur ajouté à chaque requête ; aucun tant que connecter(...) n'est pas appelé. */
    private RequestPostProcessor utilisateurConnecte = requete -> requete;
    @Autowired
    private OffreDepot offreDepot;
    @Autowired
    private FormationDepot formationDepot;
    @Autowired
    private UtilisateurDepot utilisateurDepot;
    @Autowired
    private ParcoursDepot parcoursDepot;
    @Autowired
    private CacheManager cacheManager;
    @Autowired
    private EntityManager entityManager;

    @BeforeEach
    void viderLeCache() {
        Cache cache = cacheManager.getCache(ConfigurationCacheOffres.CACHE_OFFRES);
        if (cache != null) {
            cache.clear();
        }
    }

    @AfterEach
    void nettoyerSecurite() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void listeLesOffresOuvertesTrieesParDateDePublicationDecroissanteAvecPagination() throws Exception {
        Formation formation = formationDepot.save(new Formation("Développement web"));
        Utilisateur auteur = administrateur("pagination");
        Offre ancienne = offre("Ancienne", formation, auteur);
        Offre recente = offre("Récente", formation, auteur);
        Offre intermediaire = offre("Intermédiaire", formation, auteur);
        offreDepot.saveAllAndFlush(List.of(ancienne, recente, intermediaire));
        fixerDatePublication(ancienne, LocalDateTime.now().minusDays(3));
        fixerDatePublication(intermediaire, LocalDateTime.now().minusDays(2));
        fixerDatePublication(recente, LocalDateTime.now().minusDays(1));
        connecter(auteur.getEmail(), "ROLE_ADMIN");

        mockMvc.perform(get("/offres").param("page", "0").param("size", "2").with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].titre").value("Récente"))
                .andExpect(jsonPath("$.content[1].titre").value("Intermédiaire"))
                .andExpect(jsonPath("$.content[0].typeContrat").value("STAGE"))
                .andExpect(jsonPath("$.content[0].organisation").value("Orange"))
                .andExpect(jsonPath("$.content[0].datePublication").exists())
                .andExpect(jsonPath("$.content[0].dateLimite").doesNotExist())
                .andExpect(jsonPath("$.content[0].description").doesNotExist());

        mockMvc.perform(get("/offres").param("page", "1").param("size", "2").with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].titre").value("Ancienne"));

        mockMvc.perform(get("/offres").with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(20));
    }

    @Test
    void filtreUniquementLesOffresQuiCiblentLaFormationChoisie() throws Exception {
        Formation web = formationDepot.save(new Formation("Développement web"));
        Formation data = formationDepot.save(new Formation("Data"));
        Utilisateur auteur = administrateur("filtre-formation");
        Offre offreWeb = offre("Offre web", web, auteur);
        Offre offreData = offre("Offre data", data, auteur);
        Offre offreLesDeux = offre("Offre web et data", web, auteur);
        offreLesDeux.getFormations().add(data);
        offreDepot.saveAllAndFlush(List.of(offreWeb, offreData, offreLesDeux));
        connecter(auteur.getEmail(), "ROLE_ADMIN");

        mockMvc.perform(get("/offres").param("formation", web.getId().toString()).with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].titre").value("Offre web et data"))
                .andExpect(jsonPath("$.content[1].titre").value("Offre web"));

        mockMvc.perform(get("/offres").param("formation", "999999").with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.content.length()").value(0));
    }

    @Test
    void exclutLesOffresClotureesOuExpireesDeLaListeEtAfficheLeStatutExpireDansLeDetail() throws Exception {
        Formation formation = formationDepot.save(new Formation("Développement web"));
        Utilisateur auteur = administrateur("statut");
        Offre ouverte = offre("Ouverte", formation, auteur);
        Offre cloturee = offre("Clôturée", formation, auteur);
        cloturee.setStatut(StatutOffre.CLOTUREE);
        Offre depassee = offre("Date limite passée", formation, auteur);
        depassee.setDateLimite(LocalDateTime.now().minusHours(1));
        offreDepot.saveAllAndFlush(List.of(ouverte, cloturee, depassee));
        connecter(auteur.getEmail(), "ROLE_ADMIN");

        mockMvc.perform(get("/offres").with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].titre").value("Ouverte"));

        mockMvc.perform(get("/offres").param("statut", "CLOTUREE").with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].titre").value("Clôturée"));

        mockMvc.perform(get("/offres/{id}", depassee.getId()).with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("EXPIREE"))
                .andExpect(jsonPath("$.description").value("Description initiale"))
                .andExpect(jsonPath("$.competencesRequises").value("Java"))
                .andExpect(jsonPath("$.contactCandidature").value("rh@exemple.com"))
                .andExpect(jsonPath("$.formationsIds[0]").value(formation.getId().intValue()));

        mockMvc.perform(get("/offres/{id}", 999_999L).with(utilisateurConnecte))
                .andExpect(status().isNotFound());
    }

    @Test
    void reserveLeFiltreStatutAuxAdministrateurs() throws Exception {
        Formation formation = formationDepot.save(new Formation("Développement web"));
        Utilisateur participant = participant("statut-refuse");
        offreDepot.saveAndFlush(offre("Stage Java", formation, administrateur("auteur-statut")));
        connecter(participant.getEmail(), "ROLE_PARTICIPANT");

        mockMvc.perform(get("/offres").param("statut", "CLOTUREE").with(utilisateurConnecte))
                .andExpect(status().isForbidden());
    }

    @Test
    void rechercheParMotCleIgnoreLesAccentsEtLesMajusculesSurLesOffresOuvertes() throws Exception {
        Formation formation = formationDepot.save(new Formation("Développement web"));
        Utilisateur auteur = administrateur("motcle");
        Offre java = offre("Stage développeur Java", formation, auteur);
        java.setDescription("Développement d'une application JAVA à Orange");
        Offre autre = offre("Emploi data", formation, auteur);
        autre.setOrganisation("École Supérieure");
        Offre fermee = offre("Stage développeur Java clôturé", formation, auteur);
        fermee.setStatut(StatutOffre.CLOTUREE);
        offreDepot.saveAllAndFlush(List.of(java, autre, fermee));
        connecter(auteur.getEmail(), "ROLE_ADMIN");

        mockMvc.perform(get("/offres").param("motCle", "java").with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].titre").value("Stage développeur Java"));

        mockMvc.perform(get("/offres").param("motCle", "developpeur").with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].titre").value("Stage développeur Java"));

        mockMvc.perform(get("/offres").param("motCle", "ECOLE").with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].titre").value("Emploi data"));

        mockMvc.perform(get("/offres").param("motCle", "inexistant").with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void combineMotCleEtFiltreFormation() throws Exception {
        Formation web = formationDepot.save(new Formation("Développement web"));
        Formation data = formationDepot.save(new Formation("Data"));
        Utilisateur auteur = administrateur("combinaison");
        Offre ciblee = offre("Stage développeur Java", web, auteur);
        Offre autreFormation = offre("Emploi développeur Java", data, auteur);
        offreDepot.saveAllAndFlush(List.of(ciblee, autreFormation));
        connecter(auteur.getEmail(), "ROLE_ADMIN");

        mockMvc.perform(get("/offres")
                .param("motCle", "java")
                .param("formation", web.getId().toString()).with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].titre").value("Stage développeur Java"));
    }

    @Test
    void mesFormationsNeRetientQueLesFormationsValideesDuParticipant() throws Exception {
        Formation validee = formationDepot.save(new Formation("Développement web"));
        Formation enAttente = formationDepot.save(new Formation("Data"));
        Formation autre = formationDepot.save(new Formation("Design"));
        Utilisateur auteur = administrateur("mes-formations");
        Utilisateur participant = participant("mes-formations");
        Parcours parcoursValide = new Parcours(participant, validee);
        parcoursValide.ajouterPeriode(StatutParcours.TERMINEE, null, null, false).valider();
        parcoursDepot.save(parcoursValide);
        Parcours parcoursEnAttente = new Parcours(participant, enAttente);
        parcoursEnAttente.ajouterPeriode(StatutParcours.EN_COURS, null, null, false);
        parcoursDepot.save(parcoursEnAttente);
        offreDepot.saveAllAndFlush(List.of(
                offre("Offre web", validee, auteur),
                offre("Offre data", enAttente, auteur),
                offre("Offre design", autre, auteur)));
        connecter(participant.getEmail(), "ROLE_PARTICIPANT");

        mockMvc.perform(get("/offres").param("mesFormations", "true").with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].titre").value("Offre web"));
    }

    @Test
    void mesFormationsNeMelangePasLesResultatsDeDeuxParticipantsDansLeCache() throws Exception {
        Formation web = formationDepot.save(new Formation("Développement web"));
        Formation data = formationDepot.save(new Formation("Data"));
        Utilisateur auteur = administrateur("cache-participants");
        Utilisateur premier = participant("cache-premier");
        Utilisateur second = participant("cache-second");
        Parcours parcoursPremier = new Parcours(premier, web);
        parcoursPremier.ajouterPeriode(StatutParcours.TERMINEE, null, null, false).valider();
        parcoursDepot.save(parcoursPremier);
        Parcours parcoursSecond = new Parcours(second, data);
        parcoursSecond.ajouterPeriode(StatutParcours.TERMINEE, null, null, false).valider();
        parcoursDepot.save(parcoursSecond);
        offreDepot.saveAllAndFlush(List.of(
                offre("Offre web", web, auteur),
                offre("Offre data", data, auteur)));

        connecter(premier.getEmail(), "ROLE_PARTICIPANT");
        mockMvc.perform(get("/offres").param("mesFormations", "true").with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].titre").value("Offre web"));

        connecter(second.getEmail(), "ROLE_PARTICIPANT");
        mockMvc.perform(get("/offres").param("mesFormations", "true").with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].titre").value("Offre data"));
    }

    @Test
    void refuseUnMotCleTropLong() throws Exception {
        Formation formation = formationDepot.save(new Formation("Développement web"));
        connecter(administrateur("motcle-long").getEmail(), "ROLE_ADMIN");

        mockMvc.perform(get("/offres").param("motCle", "a".repeat(101)).with(utilisateurConnecte))
                .andExpect(status().isBadRequest());
    }

    @Test
    void refuseUnePageTropGrande() throws Exception {
        Formation formation = formationDepot.save(new Formation("Développement web"));
        connecter(administrateur("page-trop-grande").getEmail(), "ROLE_ADMIN");

        mockMvc.perform(get("/offres").param("page", "2147483647").param("size", "100").with(utilisateurConnecte))
                .andExpect(status().isBadRequest());
        // Décalage représentable en int mais trop coûteux pour PostgreSQL.
        mockMvc.perform(get("/offres").param("page", "1001").param("size", "100").with(utilisateurConnecte))
                .andExpect(status().isBadRequest());
    }

    @Test
    void refuseMesFormationsPourUnAdministrateur() throws Exception {
        Formation formation = formationDepot.save(new Formation("Développement web"));
        Utilisateur auteur = administrateur("mes-formations-admin");
        offreDepot.saveAndFlush(offre("Offre web", formation, auteur));
        connecter(auteur.getEmail(), "ROLE_ADMIN");

        mockMvc.perform(get("/offres").param("mesFormations", "true").with(utilisateurConnecte))
                .andExpect(status().isForbidden());
    }

    /**
     * Connecte cet utilisateur pour les requêtes suivantes, comme le filtre JWT :
     * e-mail comme nom, rôle ROLE_ADMIN ou ROLE_PARTICIPANT.
     */
    private void connecter(String email, String role) {
        utilisateurConnecte = ConnexionSimulee.connecte(email, Role.valueOf(role.replace("ROLE_", "")));
    }

    private Utilisateur administrateur(String suffixe) {
        return utilisateurDepot.saveAndFlush(new Utilisateur(
                "Test", "Admin", "admin-" + suffixe + "@exemple.com", Role.ADMIN, StatutCompte.ACTIF));
    }

    private Utilisateur participant(String suffixe) {
        return utilisateurDepot.saveAndFlush(new Utilisateur(
                "Test", "Participant", "participant-" + suffixe + "@exemple.com",
                Role.PARTICIPANT, StatutCompte.ACTIF));
    }

    private Offre offre(String titre, Formation formation, Utilisateur auteur) {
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

    private void fixerDatePublication(Offre offre, LocalDateTime date) {
        entityManager.flush();
        entityManager.createNativeQuery("UPDATE offre SET date_publication = :date WHERE id = :id")
                .setParameter("date", date)
                .setParameter("id", offre.getId())
                .executeUpdate();
        entityManager.clear();
    }
}
