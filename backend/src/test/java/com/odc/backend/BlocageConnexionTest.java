package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;

import jakarta.persistence.EntityManager;

/** Blocage du compte après 5 échecs de connexion en 15 minutes (tâche 6, section 4.2, V3) avec PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class BlocageConnexionTest {

    private static final String MOT_DE_PASSE = "MotDePasse2026";
    private static final String MESSAGE_BLOCAGE = "Compte bloqué pendant 15 minutes après 5 échecs de connexion. "
            + "Réessayez plus tard ou utilisez « Mot de passe oublié ».";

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

    @Test
    void cinqEchecsBloquentLeCompteMemeAvecLeBonMotDePasse() throws Exception {
        Utilisateur awa = compte();

        for (int i = 1; i <= 4; i++) {
            mockMvc.perform(connexion("Faux" + i + "xxxxx"))
                    .andExpect(status().isUnauthorized());
        }
        mockMvc.perform(connexion("Faux5xxxxx"))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.code").value(423))
                .andExpect(jsonPath("$.message").value(MESSAGE_BLOCAGE));

        // Pendant le blocage, la réponse ne dit pas si le mot de passe est juste
        mockMvc.perform(connexion(MOT_DE_PASSE))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.message").value(MESSAGE_BLOCAGE));

        // Le blocage dure 15 minutes (marge : now() est l'heure de début de la transaction du test)
        Long secondes = jdbc.queryForObject(
                "select extract(epoch from (bloque_jusqua - now()))::bigint from utilisateur where id = ?",
                Long.class, awa.getId());
        assertThat(secondes).isBetween(14 * 60L, 16 * 60L);
    }

    @Test
    void apres15MinutesLaConnexionEstDeNouveauPossible() throws Exception {
        Utilisateur awa = compte();
        for (int i = 1; i <= 5; i++) {
            mockMvc.perform(connexion("Faux" + i + "xxxxx"));
        }
        // On simule la fin des 15 minutes
        jdbc.update("update utilisateur set bloque_jusqua = now() - interval '1 second' where id = ?", awa.getId());
        entityManager.clear();

        mockMvc.perform(connexion(MOT_DE_PASSE))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();
        Utilisateur apres = utilisateurDepot.findById(awa.getId()).orElseThrow();
        assertThat(apres.getNombreEchecs()).isZero();
        assertThat(apres.getBloqueJusqua()).isNull();
    }

    @Test
    void unCinquiemeEchecPlusDe15MinutesApresLePremierNeBloquePas() throws Exception {
        Utilisateur awa = compte();
        for (int i = 1; i <= 4; i++) {
            mockMvc.perform(connexion("Faux" + i + "xxxxx")).andExpect(status().isUnauthorized());
        }
        // Le premier échec (colonne date_premier_echec de la V3) date de 16 minutes
        jdbc.update("update utilisateur set date_premier_echec = now() - interval '16 minutes' where id = ?",
                awa.getId());
        entityManager.clear();

        mockMvc.perform(connexion("Faux5xxxxx"))
                .andExpect(status().isUnauthorized());

        entityManager.flush();
        entityManager.clear();
        Utilisateur apres = utilisateurDepot.findById(awa.getId()).orElseThrow();
        assertThat(apres.getBloqueJusqua()).isNull();
        assertThat(apres.getNombreEchecs()).isEqualTo(1);
        assertThat(apres.getDatePremierEchec()).isNotNull();
    }

    @Test
    void uneConnexionReussieRemetLeCompteurAZero() throws Exception {
        Utilisateur awa = compte();
        for (int i = 1; i <= 4; i++) {
            mockMvc.perform(connexion("Faux" + i + "xxxxx"));
        }

        mockMvc.perform(connexion(MOT_DE_PASSE)).andExpect(status().isOk());
        // 4 nouveaux échecs ne suffisent pas à bloquer
        for (int i = 1; i <= 4; i++) {
            mockMvc.perform(connexion("Faux" + i + "xxxxx")).andExpect(status().isUnauthorized());
        }

        entityManager.flush();
        entityManager.clear();
        assertThat(utilisateurDepot.findById(awa.getId()).orElseThrow().getBloqueJusqua()).isNull();
    }

    private RequestBuilder connexion(String motDePasse) {
        return post("/auth/connexion").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"awa@exemple.com\",\"motDePasse\":\"" + motDePasse + "\"}");
    }

    private Utilisateur compte() {
        Utilisateur awa = new Utilisateur("Kaboré", "Awa", "awa@exemple.com", Role.PARTICIPANT, StatutCompte.ACTIF);
        awa.setMotDePasse(encodeurMotDePasse.encode(MOT_DE_PASSE));
        return utilisateurDepot.saveAndFlush(awa);
    }
}
