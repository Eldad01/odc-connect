package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.odc.backend.depot.ConversationDepot;
import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.MembreGroupeDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Conversation;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.MembreGroupe;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.RoleGroupe;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;

/**
 * Lot 12 : ETag de GET /positions (appelée toutes les 5 secondes). Sans
 * @Transactional : les changements sont réellement validés, ce qui augmente la
 * version de la carte « après validation ». Le compteur de connexions est celui
 * d'EtatMessagerieTest (même contexte Spring).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, EtatMessagerieTest.CompteurConnexions.class })
class CarteEtagTest {

    private static final double[] OUAGA = { 12.371234, -1.523456 };

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UtilisateurDepot utilisateurDepot;
    @Autowired
    private ConversationDepot conversationDepot;
    @Autowired
    private FormationDepot formationDepot;
    @Autowired
    private GroupeDepot groupeDepot;
    @Autowired
    private MembreGroupeDepot membreDepot;
    @Autowired
    private JdbcTemplate jdbc;

    private final List<Long> utilisateurs = new ArrayList<>();
    private Formation formation;
    private Utilisateur awa;
    private Utilisateur ben;

    @BeforeEach
    void preparer() throws InterruptedException {
        eviterLaFinDeLaMinute();
        awa = utilisateur("Awa");
        ben = utilisateur("Ben");
    }

    @AfterEach
    void nettoyer() {
        if (formation != null) {
            jdbc.update("DELETE FROM membre_groupe WHERE groupe_id IN (SELECT id FROM groupe WHERE formation_id = ?)",
                    formation.getId());
            jdbc.update("DELETE FROM groupe WHERE formation_id = ?", formation.getId());
            jdbc.update("DELETE FROM formation WHERE id = ?", formation.getId());
        }
        for (Long id : utilisateurs) {
            jdbc.update("DELETE FROM partage_position WHERE utilisateur_id = ?", id);
            jdbc.update("DELETE FROM conversation WHERE utilisateur_a_id = ? OR utilisateur_b_id = ?", id, id);
            jdbc.update("DELETE FROM utilisateur WHERE id = ?", id);
        }
    }

    /** L'ETag contient la minute en cours : on évite qu'elle change au milieu d'un test. */
    private static void eviterLaFinDeLaMinute() throws InterruptedException {
        int seconde = LocalTime.now().getSecond();
        if (seconde >= 50) {
            Thread.sleep((61 - seconde) * 1000L);
        }
    }

    private Utilisateur utilisateur(String prenom) {
        Utilisateur utilisateur = utilisateurDepot.save(new Utilisateur("Carte", prenom,
                "carte-etag-" + UUID.randomUUID() + "@exemple.com", Role.PARTICIPANT, StatutCompte.ACTIF));
        utilisateurs.add(utilisateur.getId());
        return utilisateur;
    }

    private static RequestPostProcessor connecte(Utilisateur utilisateur) {
        return jwt().jwt(jeton -> jeton.subject(utilisateur.getEmail()).claim("id", utilisateur.getId())
                .claim("role", utilisateur.getRole().name()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + utilisateur.getRole().name()));
    }

    private void partager(Utilisateur moi, String visibilite, double[] point) throws Exception {
        mockMvc.perform(patch("/positions/reglages").with(connecte(moi)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\":true,\"visibilite\":\"" + visibilite + "\"}"))
                .andExpect(status().isOk());
        placer(moi, point);
    }

    private void placer(Utilisateur moi, double[] point) throws Exception {
        mockMvc.perform(post("/positions/moi/coordonnees").with(connecte(moi))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"latitude\":" + point[0] + ",\"longitude\":" + point[1] + "}"))
                .andExpect(status().isOk());
    }

    private ResultActions carte(Utilisateur moi, String etag) throws Exception {
        var requete = get("/positions").with(connecte(moi));
        if (etag != null) {
            requete.header(HttpHeaders.IF_NONE_MATCH, etag);
        }
        return mockMvc.perform(requete);
    }

    private String etag(Utilisateur moi) throws Exception {
        String etag = carte(moi, null).andExpect(status().isOk()).andExpect(header().exists(HttpHeaders.ETAG))
                .andReturn().getResponse().getHeader(HttpHeaders.ETAG);
        assertThat(etag).isNotBlank();
        return etag;
    }

    /** Avec l'ancien ETag : 200 et un nouvel ETag. */
    private String changement(Utilisateur moi, String ancien) throws Exception {
        String nouveau = carte(moi, ancien).andExpect(status().isOk())
                .andReturn().getResponse().getHeader(HttpHeaders.ETAG);
        assertThat(nouveau).isNotEqualTo(ancien);
        return nouveau;
    }

    // ---------------------------------------------------------------- tests

    @Test
    void rienDeNouveauRepond304SansAucuneConnexionALaBase() throws Exception {
        partager(awa, "TOUS", OUAGA);
        String etag = carte(ben, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andReturn().getResponse().getHeader(HttpHeaders.ETAG);

        long avant = EtatMessagerieTest.CompteurConnexions.CONNEXIONS.get();
        carte(ben, etag).andExpect(status().isNotModified()).andExpect(header().string(HttpHeaders.ETAG, etag));
        assertThat(EtatMessagerieTest.CompteurConnexions.CONNEXIONS.get()).isEqualTo(avant);
    }

    @Test
    void deuxUtilisateursOntDesEtagsDifferents() throws Exception {
        partager(awa, "TOUS", OUAGA);
        String etagAwa = etag(awa);
        String etagBen = etag(ben);

        assertThat(etagAwa).isNotEqualTo(etagBen).contains("-" + awa.getId() + "-");
        // L'ETag de Ben ne vaut rien pour Awa.
        carte(awa, etagBen).andExpect(status().isOk());
    }

    @Test
    void unNouveauContactChangeLEtag() throws Exception {
        partager(awa, "CONTACTS", OUAGA);
        String etag = carte(ben, null).andExpect(jsonPath("$.totalElements").value(0))
                .andReturn().getResponse().getHeader(HttpHeaders.ETAG);
        carte(ben, etag).andExpect(status().isNotModified());

        conversationDepot.save(Conversation.privee(awa, ben));

        changement(ben, etag);
        carte(ben, null).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(awa.getId()));
    }

    @Test
    void laSuspensionDUnCompteQuiPartageChangeLEtag() throws Exception {
        partager(awa, "TOUS", OUAGA);
        String etag = carte(ben, null).andExpect(jsonPath("$.totalElements").value(1))
                .andReturn().getResponse().getHeader(HttpHeaders.ETAG);

        Utilisateur suspendu = utilisateurDepot.findById(awa.getId()).orElseThrow();
        suspendu.setStatut(StatutCompte.SUSPENDU_INACTIF);
        utilisateurDepot.save(suspendu);

        changement(ben, etag);
        carte(ben, null).andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void lesDestinatairesEtLesMembresDUnGroupeChangentLEtag() throws Exception {
        Utilisateur kadi = utilisateur("Kadi");
        partager(awa, "TOUS", OUAGA);
        String etag = etag(ben);

        mockMvc.perform(patch("/positions/reglages").with(connecte(awa)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"visibilite\":\"CHOISIS\",\"destinataires\":[" + kadi.getId() + "]}"))
                .andExpect(status().isOk());
        etag = changement(ben, etag);
        carte(ben, null).andExpect(jsonPath("$.totalElements").value(0));

        formation = formationDepot.save(new Formation("Formation carte " + UUID.randomUUID()));
        Groupe groupe = groupeDepot.save(new Groupe(formation, "Groupe carte " + UUID.randomUUID(), null,
                LocalDateTime.now()));
        membreDepot.save(new MembreGroupe(groupe, kadi, RoleGroupe.MEMBRE, LocalDateTime.now()));
        changement(ben, etag);
    }

    @Test
    void unPointArrondiInchangeNeChangePasLEtag() throws Exception {
        partager(awa, "TOUS", OUAGA);
        String etag = etag(ben);

        // Quelques mètres plus loin : même point au niveau VILLE, la carte ne change pas.
        placer(awa, new double[] { 12.372, -1.524 });
        carte(ben, etag).andExpect(status().isNotModified());

        // Un autre point arrondi : nouvel ETag.
        placer(awa, new double[] { 12.48, -1.524 });
        changement(ben, etag);
    }
}
