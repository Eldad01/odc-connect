package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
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
import com.odc.backend.entite.StatutParcours;
import com.odc.backend.entite.TypeOffre;
import com.odc.backend.entite.Utilisateur;

/**
 * Cache de la liste des offres partagé : une liste qui est la même pour tous
 * n'est calculée qu'une fois pour tous les utilisateurs ; « mes formations » et
 * le filtre de statut restent propres à chaque compte.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class OffresCachePartageTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private CacheManager cacheManager;
    @Autowired
    private UtilisateurDepot utilisateurDepot;
    @Autowired
    private FormationDepot formationDepot;
    @Autowired
    private OffreDepot offreDepot;
    @Autowired
    private ParcoursDepot parcoursDepot;

    private Formation web;
    private Formation data;
    private Utilisateur awa;
    private Utilisateur ben;
    private Utilisateur chef;

    @BeforeEach
    void preparer() {
        cache().clear();
        web = formationDepot.save(new Formation("Développement web"));
        data = formationDepot.save(new Formation("Data science"));
        chef = compte("chef", Role.ADMIN);
        awa = compte("awa", Role.PARTICIPANT);
        ben = compte("ben", Role.PARTICIPANT);
        formationValidee(awa, web);
        formationValidee(ben, data);
        offre("Stage Angular", web);
        offre("Analyste de données", data);
    }

    @Test
    void uneListeCommuneEstCalculeeUneSeuleFoisPourTousLesUtilisateurs() throws Exception {
        mockMvc.perform(get("/offres").with(connecte(awa)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2));
        mockMvc.perform(get("/offres").with(connecte(ben)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2));
        mockMvc.perform(get("/offres").with(connecte(chef)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2));

        assertThat(nombreDEntrees()).isEqualTo(1);
    }

    @Test
    void mesFormationsResteProprePourChaqueParticipant() throws Exception {
        mockMvc.perform(get("/offres").param("mesFormations", "true")
                .with(connecte(awa)))
                .andExpect(jsonPath("$.content[0].titre").value("Stage Angular"))
                .andExpect(jsonPath("$.totalElements").value(1));
        mockMvc.perform(get("/offres").param("mesFormations", "true")
                .with(connecte(ben)))
                .andExpect(jsonPath("$.content[0].titre").value("Analyste de données"))
                .andExpect(jsonPath("$.totalElements").value(1));

        assertThat(nombreDEntrees()).isEqualTo(2);
    }

    @Test
    void leFiltreDeStatutEnCacheNePermetPasAUnParticipantDEviterLe403() throws Exception {
        mockMvc.perform(get("/offres").param("statut", "ACTIVE")
                .with(connecte(chef)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/offres").param("statut", "ACTIVE")
                .with(connecte(awa)))
                .andExpect(status().isForbidden());
    }

    /** Jeton simulé avec jwt() : e-mail dans « sub », identifiant et rôle comme le vrai jeton. */
    private static RequestPostProcessor connecte(Utilisateur utilisateur) {
        return jwt().jwt(jeton -> jeton.subject(utilisateur.getEmail())
                .claim("id", utilisateur.getId())
                .claim("role", utilisateur.getRole().name()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + utilisateur.getRole().name()));
    }

    private Cache cache() {
        return cacheManager.getCache(ConfigurationCacheOffres.CACHE_OFFRES);
    }

    private long nombreDEntrees() {
        var natif = (com.github.benmanes.caffeine.cache.Cache<?, ?>) cache().getNativeCache();
        natif.cleanUp();
        return natif.estimatedSize();
    }

    private Utilisateur compte(String prenom, Role role) {
        return utilisateurDepot.saveAndFlush(new Utilisateur("Test", prenom, prenom + "-cache@exemple.com", role,
                StatutCompte.ACTIF));
    }

    private void formationValidee(Utilisateur participant, Formation formation) {
        Parcours parcours = new Parcours(participant, formation);
        parcours.ajouterPeriode(StatutParcours.TERMINEE, LocalDate.of(2024, 1, 1), LocalDate.of(2024, 6, 30), true)
                .valider();
        parcoursDepot.saveAndFlush(parcours);
    }

    private void offre(String titre, Formation formation) {
        Offre offre = new Offre(titre, "Orange", TypeOffre.STAGE, "Description", "Java", "rh@exemple.com", chef);
        offre.getFormations().add(formation);
        offreDepot.saveAndFlush(offre);
    }
}
