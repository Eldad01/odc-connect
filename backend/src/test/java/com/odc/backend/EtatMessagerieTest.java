package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import javax.sql.DataSource;

import org.aopalliance.intercept.MethodInterceptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.NotificationDepot;
import com.odc.backend.depot.ParcoursDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Notification;
import com.odc.backend.entite.Parcours;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.StatutParcours;
import com.odc.backend.entite.TypeNotification;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.service.ServiceConversations;

/**
 * Interrogations « rien de nouveau » de la messagerie : GET /messagerie/etat et
 * GET /messagerie/conversations/{id}/messages?apres=... avec If-None-Match.
 * <p>
 * Ces tests ne sont PAS dans une transaction annulée : les versions changent
 * après la validation des transactions, comme en production. Ils ont leur
 * propre contexte Spring (donc leur propre base PostgreSQL), et chaque
 * connexion prise dans le réservoir est comptée : une réponse 304 ne doit en
 * prendre aucune.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, EtatMessagerieTest.CompteurConnexions.class })
@AncienComportement // lot 13 : groupes de messagerie et e-mails d'offres activés
class EtatMessagerieTest {

    /** Compte chaque connexion demandée au réservoir (HikariCP), sans rien changer d'autre. */
    @TestConfiguration
    static class CompteurConnexions {

        static final AtomicLong CONNEXIONS = new AtomicLong();

        @Bean
        static BeanPostProcessor compteurDeConnexions() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String nom) {
                    if (!(bean instanceof DataSource)) {
                        return bean;
                    }
                    ProxyFactory fabrique = new ProxyFactory(bean);
                    fabrique.setProxyTargetClass(true);
                    fabrique.addAdvice((MethodInterceptor) appel -> {
                        if (appel.getMethod().getName().equals("getConnection")) {
                            CONNEXIONS.incrementAndGet();
                        }
                        return appel.proceed();
                    });
                    return fabrique.getProxy();
                }
            };
        }
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UtilisateurDepot utilisateurDepot;
    @Autowired
    private FormationDepot formationDepot;
    @Autowired
    private ParcoursDepot parcoursDepot;
    @Autowired
    private NotificationDepot notificationDepot;
    @Autowired
    private ServiceConversations serviceConversations;
    @Autowired
    private JdbcTemplate jdbc;

    private Utilisateur awa;
    private Utilisateur binta;
    private Formation formation;
    private Long privee;
    private Long groupe;

    /** Awa et Binta, de la même formation validée, ont une conversation privée. */
    @BeforeEach
    void preparer() throws Exception {
        formation = formationDepot.save(new Formation("Formation " + UUID.randomUUID()));
        serviceConversations.creerGroupe(formation.getId());
        awa = participant("Awa");
        binta = participant("Binta");
        formationValidee(awa, formation);
        formationValidee(binta, formation);
        privee = idDe(mockMvc.perform(post("/messagerie/conversations/privees").with(connecte(awa))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"utilisateurId\":" + binta.getId() + "}"))
                .andExpect(status().isCreated()).andReturn());
        groupe = jdbcGroupe(formation);
    }

    @Test
    void etatSansChangementRepond304SansAucuneConnexionALaBase() throws Exception {
        envoyer(binta, privee, "Bonjour Awa");
        MvcResult premier = mockMvc.perform(get("/messagerie/etat").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(header().exists(HttpHeaders.ETAG))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.messagesNonLus").value(1))
                .andExpect(jsonPath("$.notificationsNonLues").value(1))
                .andReturn();
        String etag = premier.getResponse().getHeader(HttpHeaders.ETAG);
        assertThat(etag).isEqualTo("\"" + jsonVersion(premier) + "\"");

        long avant = CompteurConnexions.CONNEXIONS.get();
        mockMvc.perform(get("/messagerie/etat").with(connecte(awa)).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified())
                .andExpect(header().string(HttpHeaders.ETAG, etag));
        assertThat(CompteurConnexions.CONNEXIONS.get()).isEqualTo(avant);
    }

    @Test
    void unNouveauMessagePriveChangeLaVersionDuDestinataire() throws Exception {
        String etag = etag(awa);
        envoyer(binta, privee, "Nouveau message");
        mockMvc.perform(get("/messagerie/etat").with(connecte(awa)).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messagesNonLus").value(1));
    }

    @Test
    void unMessageDansSonGroupeChangeLaVersionSansCalculerLesMembres() throws Exception {
        String etag = etag(awa);
        envoyer(binta, groupe, "Bonjour le groupe");
        mockMvc.perform(get("/messagerie/etat").with(connecte(awa)).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messagesNonLus").value(1));
    }

    @Test
    void laLectureChangeLaVersionEtRemetLesNonLusAZero() throws Exception {
        Long message = envoyer(binta, privee, "À lire");
        String etag = etag(awa);
        mockMvc.perform(post("/messagerie/conversations/" + privee + "/lecture").with(connecte(awa))
                .contentType(MediaType.APPLICATION_JSON).content("{\"dernierMessageId\":" + message + "}"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/messagerie/etat").with(connecte(awa)).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messagesNonLus").value(0))
                .andExpect(jsonPath("$.notificationsNonLues").value(0));
    }

    @Test
    void uneNotificationCreeeOuToutesLuesChangeLaVersion() throws Exception {
        String etag = etag(awa);
        notificationDepot.save(new Notification(awa, TypeNotification.DEMANDE_ACCEPTEE, binta, null));
        MvcResult apresCreation = mockMvc.perform(get("/messagerie/etat").with(connecte(awa))
                .header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.notificationsNonLues").value(1))
                .andReturn();
        String etagApresCreation = apresCreation.getResponse().getHeader(HttpHeaders.ETAG);

        mockMvc.perform(post("/notifications/tout-lire").with(connecte(awa))).andExpect(status().isOk());
        mockMvc.perform(get("/messagerie/etat").with(connecte(awa))
                .header(HttpHeaders.IF_NONE_MATCH, etagApresCreation))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.notificationsNonLues").value(0));
    }

    @Test
    void uneNouvelleFormationValideeChangeLaVersion() throws Exception {
        Formation autre = formationDepot.save(new Formation("Autre " + UUID.randomUUID()));
        serviceConversations.creerGroupe(autre.getId());
        Long autreGroupe = jdbcGroupe(autre);
        Utilisateur chef = participant("Chef");
        formationValidee(chef, autre);
        envoyer(chef, autreGroupe, "Bienvenue");

        String etag = etag(awa);
        formationValidee(awa, autre);
        mockMvc.perform(get("/messagerie/etat").with(connecte(awa)).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messagesNonLus").value(1));
    }

    @Test
    void unCompteSuspenduNeRecoitPlusDe304() throws Exception {
        String etag = etag(awa);
        Utilisateur compte = utilisateurDepot.findById(awa.getId()).orElseThrow();
        compte.setStatut(StatutCompte.SUSPENDU_INACTIF);
        utilisateurDepot.save(compte);
        mockMvc.perform(get("/messagerie/etat").with(connecte(awa)).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isForbidden());
    }

    @Test
    void sansJetonRepond401() throws Exception {
        mockMvc.perform(get("/messagerie/etat")).andExpect(status().isUnauthorized());
    }

    @Test
    void nouveauxMessagesSansChangementRepond304SansAucuneConnexion() throws Exception {
        Long dernier = envoyer(binta, privee, "Premier");
        String adresse = "/messagerie/conversations/" + privee + "/messages?apres=" + dernier;
        MvcResult premier = mockMvc.perform(get(adresse).with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0))
                .andExpect(header().exists(HttpHeaders.ETAG))
                .andReturn();
        String etag = premier.getResponse().getHeader(HttpHeaders.ETAG);

        long avant = CompteurConnexions.CONNEXIONS.get();
        mockMvc.perform(get(adresse).with(connecte(awa)).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified());
        assertThat(CompteurConnexions.CONNEXIONS.get()).isEqualTo(avant);

        envoyer(binta, privee, "Deuxième");
        mockMvc.perform(get(adresse).with(connecte(awa)).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].contenu").value("Deuxième"));
    }

    @Test
    void lEtagDesNouveauxMessagesDependDuParametreApres() throws Exception {
        Long premier = envoyer(binta, privee, "Un");
        Long second = envoyer(binta, privee, "Deux");
        String etag = mockMvc.perform(get("/messagerie/conversations/" + privee + "/messages?apres=" + second)
                .with(connecte(awa))).andReturn().getResponse().getHeader(HttpHeaders.ETAG);
        mockMvc.perform(get("/messagerie/conversations/" + privee + "/messages?apres=" + premier)
                .with(connecte(awa)).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void uneConversationInaccessibleRepond404MemeAvecIfNoneMatch() throws Exception {
        Utilisateur etranger = participant("Etranger");
        mockMvc.perform(get("/messagerie/conversations/" + privee + "/messages?apres=0").with(connecte(etranger))
                .header(HttpHeaders.IF_NONE_MATCH, "*"))
                .andExpect(status().isNotFound());
    }

    @Test
    void sansParametreApresLaReponseNaPasDETag() throws Exception {
        envoyer(binta, privee, "Historique");
        mockMvc.perform(get("/messagerie/conversations/" + privee + "/messages").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(HttpHeaders.ETAG))
                .andExpect(jsonPath("$.length()").value(1));
    }

    // ---- Outils ----------------------------------------------------------------------------

    private String etag(Utilisateur utilisateur) throws Exception {
        return mockMvc.perform(get("/messagerie/etat").with(connecte(utilisateur)))
                .andExpect(status().isOk()).andReturn().getResponse().getHeader(HttpHeaders.ETAG);
    }

    private Long envoyer(Utilisateur expediteur, Long conversation, String texte) throws Exception {
        return idDe(mockMvc.perform(post("/messagerie/conversations/" + conversation + "/messages")
                .with(connecte(expediteur)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"contenu\":\"" + texte + "\"}"))
                .andExpect(status().isCreated()).andReturn());
    }

    private Long jdbcGroupe(Formation f) {
        return jdbc.queryForObject("SELECT id FROM conversation WHERE formation_id = ?", Long.class, f.getId());
    }

    private Utilisateur participant(String prenom) {
        return utilisateurDepot.save(new Utilisateur("Participant", prenom,
                prenom.toLowerCase() + "-" + UUID.randomUUID() + "@exemple.com", Role.PARTICIPANT,
                StatutCompte.ACTIF));
    }

    private void formationValidee(Utilisateur participant, Formation f) {
        Parcours parcours = new Parcours(participant, f);
        parcours.ajouterPeriode(StatutParcours.TERMINEE, LocalDate.of(2024, 1, 1), LocalDate.of(2024, 6, 30), true)
                .valider();
        parcoursDepot.save(parcours);
    }

    private static Long idDe(MvcResult resultat) throws Exception {
        return Long.valueOf(resultat.getResponse().getContentAsString().replaceAll(".*?\"id\":(\\d+).*", "$1"));
    }

    private static String jsonVersion(MvcResult resultat) throws Exception {
        return resultat.getResponse().getContentAsString().replaceAll(".*\"version\":\"([^\"]+)\".*", "$1");
    }

    private static RequestPostProcessor connecte(Utilisateur utilisateur) {
        return jwt().jwt(jeton -> jeton.subject(utilisateur.getEmail())
                .claim("id", utilisateur.getId())
                .claim("role", utilisateur.getRole().name()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + utilisateur.getRole().name()));
    }
}
