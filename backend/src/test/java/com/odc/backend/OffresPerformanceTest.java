package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.github.benmanes.caffeine.cache.Policy;

import com.odc.backend.configuration.ConfigurationCacheOffres;
import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.OffreDepot;
import com.odc.backend.depot.OffreDepotRequetesImpl;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Offre;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.TypeOffre;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.service.CompteurConsultations;

import jakarta.persistence.EntityManager;

/**
 * Vérifie la performance de la consultation des offres (section 4.1) : compteur
 * en une requête, cache de 30 s maximum invalidé à l'écriture et utilisation des
 * index par le planificateur PostgreSQL.
 */
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Import(TestcontainersConfiguration.class)
@Transactional
class OffresPerformanceTest {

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
    private CacheManager cacheManager;
    @Autowired
    private CompteurConsultations compteurConsultations;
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
    void compteurAugmenteDUneUniteParConsultationSansReenregistrerLOffre() throws Exception {
        Formation formation = formationDepot.save(new Formation("Développement web"));
        Utilisateur auteur = administrateur("compteur");
        Offre offre = offreDepot.saveAndFlush(offre("Stage Java", formation, auteur));
        connecter(auteur.getEmail(), "ROLE_ADMIN");

        mockMvc.perform(get("/offres/{id}", offre.getId()).with(utilisateurConnecte)).andExpect(status().isOk());
        mockMvc.perform(get("/offres/{id}", offre.getId()).with(utilisateurConnecte)).andExpect(status().isOk());

        // Les consultations sont comptées en mémoire puis écrites par lot (toutes les 30 s).
        compteurConsultations.ecrire();
        entityManager.clear();
        assertThat(offreDepot.findById(offre.getId()).orElseThrow().getNombreConsultations())
                .isEqualTo(2);
    }

    @Test
    void cacheDeLaListeEstVideALaPublicationDuneNouvelleOffre() throws Exception {
        Formation formation = formationDepot.save(new Formation("Développement web"));
        Utilisateur auteur = administrateur("cache");
        String demande = """
                {
                  "titre":"Stage Java",
                  "organisation":"Orange",
                  "typeContrat":"STAGE",
                  "description":"Description",
                  "competencesRequises":"Java",
                  "contactCandidature":"rh@exemple.com",
                  "formationsIds":[%d]
                }
                """.formatted(formation.getId());
        connecter(auteur.getEmail(), "ROLE_ADMIN");

        // Première consultation : liste vide mise en cache.
        mockMvc.perform(get("/offres").with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        // Insertion directe (hors service) : le cache renvoie encore la liste vide.
        offreDepot.saveAndFlush(offre("Offre en base", formation, auteur));
        mockMvc.perform(get("/offres").with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        // Publication via l'API : le cache est vidé, les deux offres apparaissent.
        mockMvc.perform(post("/offres")
                .contentType(MediaType.APPLICATION_JSON)
                .content(demande).with(utilisateurConnecte))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/offres").with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));
        assertThat(ConfigurationCacheOffres.DUREE_CACHE_SECONDES).isLessThanOrEqualTo(30);
    }

    @Test
    void cacheDeLaListeEstVideALaModificationALaClotureEtALaSuppression() throws Exception {
        Formation formation = formationDepot.save(new Formation("Développement web"));
        Utilisateur auteur = administrateur("eviction");
        String demande = """
                {
                  "titre":"Stage Java",
                  "organisation":"Orange",
                  "typeContrat":"STAGE",
                  "description":"Description",
                  "competencesRequises":"Java",
                  "contactCandidature":"rh@exemple.com",
                  "formationsIds":[%d]
                }
                """.formatted(formation.getId());
        connecter(auteur.getEmail(), "ROLE_ADMIN");

        mockMvc.perform(post("/offres")
                .contentType(MediaType.APPLICATION_JSON)
                .content(demande).with(utilisateurConnecte))
                .andExpect(status().isCreated());
        Long id = offreDepot.findAll().get(0).getId();
        mockMvc.perform(get("/offres").with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].titre").value("Stage Java"));

        mockMvc.perform(patch("/offres/{id}", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"titre\":\"Stage Kotlin\"}").with(utilisateurConnecte))
                .andExpect(status().isOk());
        mockMvc.perform(get("/offres").with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].titre").value("Stage Kotlin"));

        mockMvc.perform(put("/offres/{id}", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content(demande.replace("Stage Java", "Emploi Java")).with(utilisateurConnecte))
                .andExpect(status().isOk());
        mockMvc.perform(get("/offres").with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].titre").value("Emploi Java"));

        mockMvc.perform(patch("/offres/{id}/cloture", id).with(utilisateurConnecte))
                .andExpect(status().isOk());
        mockMvc.perform(get("/offres").with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(get("/offres").param("statut", "CLOTUREE").with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(delete("/offres/{id}", id).with(utilisateurConnecte))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/offres").param("statut", "CLOTUREE").with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void cacheCaffeineExpireApresTrenteSecondesAuMaximum() {
        Cache cache = cacheManager.getCache(ConfigurationCacheOffres.CACHE_OFFRES);
        assertThat(cache).isNotNull();
        assertThat(cache.getNativeCache()).isInstanceOf(com.github.benmanes.caffeine.cache.Cache.class);
        Optional<? extends Policy.FixedExpiration<?, ?>> expiration =
                ((com.github.benmanes.caffeine.cache.Cache<?, ?>) cache.getNativeCache())
                        .policy().expireAfterWrite();
        assertThat(expiration).isPresent();
        assertThat(expiration.orElseThrow().getExpiresAfter()).isLessThanOrEqualTo(Duration.ofSeconds(30));
    }

    @Test
    void cacheDeLaListeEstVideALExpirationAutomatiqueDesOffres() throws Exception {
        Formation formation = formationDepot.save(new Formation("Développement web"));
        Utilisateur auteur = administrateur("expiration-cache");
        Offre offre = offre("Offre expirée", formation, auteur);
        offre.setDateLimite(LocalDateTime.now().minusHours(1));
        offreDepot.saveAndFlush(offre);
        connecter(auteur.getEmail(), "ROLE_ADMIN");

        mockMvc.perform(get("/offres").param("statut", "ACTIVE").with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        // TacheExpiration (Paré) appelle directement le dépôt, sans passer par ServiceOffre.
        offreDepot.expirerOffresDepassees(LocalDateTime.now());

        mockMvc.perform(get("/offres").param("statut", "ACTIVE").with(utilisateurConnecte))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void listeFiltreEtRechercheUtilisentLesIndexSurQuelquesMilliersDoffres() {
        Formation web = formationDepot.save(new Formation("Développement web"));
        Formation data = formationDepot.save(new Formation("Data"));
        Formation design = formationDepot.save(new Formation("Design"));
        Utilisateur auteur = administrateur("index");
        entityManager.flush();
        entityManager.createNativeQuery("""
                INSERT INTO offre (titre, organisation, type_contrat, description,
                    competences_requises, contact_candidature, date_publication,
                    date_limite, statut, auteur_id, nombre_consultations)
                SELECT CASE WHEN i % 200 = 0 THEN 'Stage developpeur Java ' || i
                            ELSE 'Offre ' || i END,
                       'Orange', 'STAGE', 'Description de l offre ' || i,
                       'Java', 'rh@exemple.com',
                       NOW() - (i || ' minutes')::interval,
                       NULL,
                       CASE WHEN i <= 2000 THEN 'ACTIVE' ELSE 'CLOTUREE' END,
                       :auteurId, 0
                FROM generate_series(1, 3000) i
                """)
                .setParameter("auteurId", auteur.getId())
                .executeUpdate();
        entityManager.createNativeQuery("""
                INSERT INTO offre_formation (offre_id, formation_id)
                SELECT id, CASE WHEN id % 3 = 0 THEN :webId
                                WHEN id % 3 = 1 THEN :dataId
                                ELSE :designId END
                FROM offre
                """)
                .setParameter("webId", web.getId())
                .setParameter("dataId", data.getId())
                .setParameter("designId", design.getId())
                .executeUpdate();
        entityManager.createNativeQuery("ANALYZE offre").executeUpdate();
        entityManager.createNativeQuery("ANALYZE offre_formation").executeUpdate();

        String limite = " LIMIT 20";

        String planListe = expliquer(
                OffreDepotRequetesImpl.construireSqlIdentifiants(null, null, null, null) + limite,
                null, null);
        assertThat(planListe).contains("idx_offre_statut_publication");

        String planFiltre = expliquer(
                OffreDepotRequetesImpl.construireSqlIdentifiants(web.getId(), null, null, null) + limite,
                web.getId(), null);
        assertThat(planFiltre).contains("idx_offre_statut_publication")
                .doesNotContain("Seq Scan on offre o")
                .satisfies(plan -> assertThat(plan)
                        .containsAnyOf("idx_offre_formation_formation", "offre_formation_pkey"));

        String planRecherche = expliquer(
                OffreDepotRequetesImpl.construireSqlIdentifiants(null, "java", null, null) + limite,
                null, "java");
        assertThat(planRecherche).contains("idx_offre_recherche");
    }

    private String expliquer(String sql, Long formationId, String motCle) {
        var requete = entityManager.createNativeQuery("EXPLAIN (ANALYZE, FORMAT TEXT) " + sql);
        requete.setParameter("maintenant", LocalDateTime.now());
        if (formationId != null) {
            requete.setParameter("formationId", formationId);
        }
        if (motCle != null) {
            requete.setParameter("motCle", motCle);
        }
        return ((List<?>) requete.getResultList()).stream()
                .map(Object::toString)
                .reduce("", (acc, ligne) -> acc + ligne + "\n");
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

    private Offre offre(String titre, Formation formation, Utilisateur auteur) {
        Offre offre = new Offre(titre, "Orange", TypeOffre.STAGE,
                "Description initiale", "Java", "rh@exemple.com", auteur);
        offre.getFormations().add(formation);
        return offre;
    }
}
