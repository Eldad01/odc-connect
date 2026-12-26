package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.TypeJeton;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.securite.CreationPremierAdministrateur;
import com.odc.backend.service.ServiceJeton;
import com.zaxxer.hikari.HikariDataSource;

/**
 * Aucune connexion à la base n'est tenue pendant un calcul BCrypt : connexion,
 * activation, nouveau mot de passe et création du premier administrateur.
 * <p>
 * Un encodeur de test lent relève, pendant chaque calcul, le nombre de connexions
 * actives du réservoir HikariCP : il doit être de 0. Ce test n'est pas
 * transactionnel (une transaction de test tiendrait elle-même une connexion) : il
 * nettoie ses données après chaque test.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, ConnexionSansTransactionTest.EncodeurEspion.class })
class ConnexionSansTransactionTest {

    private static final String EMAIL = "lent@exemple.com";
    private static final String MOT_DE_PASSE = "MotDePasse2026";

    /**
     * Encodeur BCrypt (coût 12) ralenti de 200 ms, qui note le nombre de connexions
     * actives du réservoir pendant chaque calcul. Une barrière facultative fait
     * attendre plusieurs calculs simultanés les uns les autres.
     */
    @TestConfiguration(proxyBeanMethods = false)
    static class EncodeurEspion {

        static final List<Integer> CONNEXIONS_ACTIVES = new CopyOnWriteArrayList<>();
        /** Les calculs de préparation des tests (encode) ne sont pas mesurés. */
        static final AtomicBoolean MESURE = new AtomicBoolean();
        static final AtomicReference<CyclicBarrier> BARRIERE = new AtomicReference<>();

        @Bean
        @Primary
        PasswordEncoder encodeurLent(ObjectProvider<DataSource> sourceDonnees) {
            BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder(12);
            return new PasswordEncoder() {
                @Override
                public String encode(CharSequence motDePasse) {
                    if (MESURE.get()) {
                        mesurer(sourceDonnees);
                    }
                    return bcrypt.encode(motDePasse);
                }

                @Override
                public boolean matches(CharSequence motDePasse, String empreinte) {
                    CyclicBarrier barriere = BARRIERE.get();
                    try {
                        if (barriere != null) {
                            barriere.await(10, TimeUnit.SECONDS);
                        }
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                    mesurer(sourceDonnees);
                    return bcrypt.matches(motDePasse, empreinte);
                }
            };
        }

        /** Calcul ralenti de 200 ms, pendant lequel on relève les connexions actives du réservoir. */
        static void mesurer(ObjectProvider<DataSource> sourceDonnees) {
            try {
                Thread.sleep(200);
                CONNEXIONS_ACTIVES.add(sourceDonnees.getObject().unwrap(HikariDataSource.class)
                        .getHikariPoolMXBean().getActiveConnections());
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UtilisateurDepot utilisateurDepot;
    @Autowired
    private PasswordEncoder encodeurMotDePasse;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ServiceJeton serviceJeton;
    @Autowired
    private TransactionTemplate transaction;

    private Long idCompte;

    @BeforeEach
    void preparer() {
        Utilisateur compte = new Utilisateur("Lent", "Ali", EMAIL, Role.PARTICIPANT, StatutCompte.ACTIF);
        compte.setMotDePasse(encodeurMotDePasse.encode(MOT_DE_PASSE));
        idCompte = utilisateurDepot.save(compte).getId();
        EncodeurEspion.CONNEXIONS_ACTIVES.clear();
        EncodeurEspion.BARRIERE.set(null);
        EncodeurEspion.MESURE.set(true);
    }

    @AfterEach
    void nettoyer() {
        EncodeurEspion.MESURE.set(false);
        EncodeurEspion.BARRIERE.set(null);
        jdbc.update("delete from parametres_notification where participant_id = ?", idCompte);
        jdbc.update("delete from jeton where utilisateur_id = ?", idCompte);
        jdbc.update("delete from utilisateur where id = ?", idCompte);
    }

    @Test
    void aucuneConnexionALaBaseNEstTenuePendantBCryptLorsDUneConnexionReussie() throws Exception {
        mockMvc.perform(connexion(EMAIL, MOT_DE_PASSE)).andExpect(status().isOk());

        assertThat(EncodeurEspion.CONNEXIONS_ACTIVES).containsExactly(0);
        // Le résultat est bien enregistré dans la seconde transaction (jeton de renouvellement)
        assertThat(jdbc.queryForObject("select count(*) from jeton where utilisateur_id = ?", Long.class, idCompte))
                .isEqualTo(1);
    }

    @Test
    void aucuneConnexionNEstTenuePendantBCryptLorsDUnEchecEtLEchecResteEnregistre() throws Exception {
        mockMvc.perform(connexion(EMAIL, "Faux12345")).andExpect(status().isUnauthorized());

        assertThat(EncodeurEspion.CONNEXIONS_ACTIVES).containsExactly(0);
        // L'échec est validé en base malgré la réponse 401
        assertThat(nombreEchecs()).isEqualTo(1);
    }

    @Test
    void aucuneConnexionNEstTenuePendantBCryptPourUneAdresseInconnue() throws Exception {
        mockMvc.perform(connexion("inconnu@exemple.com", MOT_DE_PASSE)).andExpect(status().isUnauthorized());

        // L'empreinte factice est vérifiée elle aussi (même temps de réponse), sans connexion tenue
        assertThat(EncodeurEspion.CONNEXIONS_ACTIVES).containsExactly(0);
    }

    @Test
    void deuxEchecsSimultanesComptentPourDeux() throws Exception {
        // Les deux calculs BCrypt s'attendent : les deux requêtes ont lu le compte avant d'écrire
        EncodeurEspion.BARRIERE.set(new CyclicBarrier(2));
        ExecutorService executeur = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> premier = executeur.submit(() -> statutConnexion("Faux12345"));
            Future<Integer> second = executeur.submit(() -> statutConnexion("Faux67890"));

            assertThat(premier.get(30, TimeUnit.SECONDS)).isEqualTo(401);
            assertThat(second.get(30, TimeUnit.SECONDS)).isEqualTo(401);
        } finally {
            executeur.shutdownNow();
        }

        assertThat(nombreEchecs()).isEqualTo(2);
        // Pendant les deux calculs simultanés, aucune connexion n'était tenue
        assertThat(EncodeurEspion.CONNEXIONS_ACTIVES).containsExactly(0, 0);
    }

    @Test
    void aucuneConnexionNEstTenuePendantBCryptLorsDeLActivation() throws Exception {
        jdbc.update("update utilisateur set statut = 'INVITATION_ENVOYEE', mot_de_passe = null where id = ?",
                idCompte);
        String lien = lien(TypeJeton.ACTIVATION);

        mockMvc.perform(motDePasse("/auth/activation", lien, "NouveauMotDePasse1")).andExpect(status().isOk());

        assertThat(EncodeurEspion.CONNEXIONS_ACTIVES).containsExactly(0);
        assertThat(jdbc.queryForObject("select statut from utilisateur where id = ?", String.class, idCompte))
                .isEqualTo("ACTIF");
        // Le nouveau mot de passe permet de se connecter
        mockMvc.perform(connexion(EMAIL, "NouveauMotDePasse1")).andExpect(status().isOk());
    }

    @Test
    void aucuneConnexionNEstTenuePendantBCryptLorsDuNouveauMotDePasse() throws Exception {
        String lien = lien(TypeJeton.REINITIALISATION);

        mockMvc.perform(motDePasse("/auth/nouveau-mot-de-passe", lien, "NouveauMotDePasse2"))
                .andExpect(status().isOk());

        assertThat(EncodeurEspion.CONNEXIONS_ACTIVES).containsExactly(0);
        mockMvc.perform(connexion(EMAIL, "NouveauMotDePasse2")).andExpect(status().isOk());
        // Le lien ne sert qu'une fois
        mockMvc.perform(motDePasse("/auth/nouveau-mot-de-passe", lien, "NouveauMotDePasse3"))
                .andExpect(status().isGone());
    }

    @Test
    void aucuneConnexionNEstTenuePendantBCryptLorsDeLaCreationDuPremierAdministrateur() {
        CreationPremierAdministrateur creation = new CreationPremierAdministrateur(utilisateurDepot,
                encodeurMotDePasse, "premier.admin@exemple.com", "Ada", "Admin", "MotDePasse2026");
        // Le .env local peut déjà avoir créé un administrateur au démarrage : il est
        // mis de côté le temps du test (base de ce test uniquement), puis rétabli
        List<Long> administrateurs = jdbc.queryForList("select id from utilisateur where role = 'ADMIN'", Long.class);
        jdbc.update("update utilisateur set role = 'PARTICIPANT' where role = 'ADMIN'");
        try {
            creation.run(null);

            assertThat(EncodeurEspion.CONNEXIONS_ACTIVES).containsExactly(0);
            assertThat(jdbc.queryForObject(
                    "select count(*) from utilisateur where email = 'premier.admin@exemple.com' and role = 'ADMIN'",
                    Long.class)).isEqualTo(1);
        } finally {
            jdbc.update("delete from utilisateur where email = 'premier.admin@exemple.com'");
            administrateurs.forEach(id -> jdbc.update("update utilisateur set role = 'ADMIN' where id = ?", id));
        }
    }

    /** Crée un lien (jeton) pour le compte de test, hors mesure. */
    private String lien(TypeJeton type) {
        EncodeurEspion.MESURE.set(false);
        String jeton = transaction.execute(statut ->
                serviceJeton.creerJeton(utilisateurDepot.findById(idCompte).orElseThrow(), type));
        EncodeurEspion.MESURE.set(true);
        return jeton;
    }

    private static RequestBuilder motDePasse(String adresse, String jeton, String motDePasse) {
        return post(adresse).contentType(MediaType.APPLICATION_JSON)
                .content("{\"jeton\":\"" + jeton + "\",\"motDePasse\":\"" + motDePasse + "\"}");
    }

    private int statutConnexion(String motDePasse) throws Exception {
        return mockMvc.perform(connexion(EMAIL, motDePasse)).andReturn().getResponse().getStatus();
    }

    private Integer nombreEchecs() {
        return jdbc.queryForObject("select nombre_echecs from utilisateur where id = ?", Integer.class, idCompte);
    }

    private static RequestBuilder connexion(String email, String motDePasse) {
        return post("/auth/connexion").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"motDePasse\":\"" + motDePasse + "\"}");
    }
}
