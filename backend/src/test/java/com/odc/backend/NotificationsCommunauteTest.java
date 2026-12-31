package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.jayway.jsonpath.JsonPath;
import com.odc.backend.depot.CategoriePublicationDepot;
import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.service.ServiceNotificationsCommunaute;

/**
 * Notifications de la communauté (lot 9), de bout en bout. Sans @Transactional :
 * chaque action est réellement validée, puis les notifications sont créées en
 * arrière-plan, comme en production. Les tests attendent donc leur arrivée.
 * Pour vérifier qu'une personne n'est PAS notifiée, on attend d'abord la
 * notification d'une autre personne créée par la même requête SQL.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class NotificationsCommunauteTest {

    private static final AtomicInteger NUMERO = new AtomicInteger();

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UtilisateurDepot utilisateurDepot;
    @Autowired
    private FormationDepot formationDepot;
    @Autowired
    private GroupeDepot groupeDepot;
    @Autowired
    private CategoriePublicationDepot categorieDepot;
    @Autowired
    private JdbcTemplate jdbc;
    @MockitoSpyBean
    private ServiceNotificationsCommunaute notifications;

    private final List<Long> comptes = new ArrayList<>();
    private Formation formation;
    private Groupe groupe;
    private Utilisateur admin;
    private Utilisateur awa;
    private Utilisateur moussa;
    private Utilisateur issa;

    @BeforeEach
    void preparer() {
        int n = NUMERO.incrementAndGet();
        formation = formationDepot.save(new Formation("Formation notifications " + n));
        groupe = groupeDepot.save(new Groupe(formation, "Groupe notifications " + n, null, LocalDateTime.now()));
        admin = compte("Admin", Role.ADMIN, StatutCompte.ACTIF, n);
        awa = compte("Awa", Role.PARTICIPANT, StatutCompte.ACTIF, n);
        moussa = compte("Moussa", Role.PARTICIPANT, StatutCompte.ACTIF, n);
        issa = compte("Issa", Role.PARTICIPANT, StatutCompte.ACTIF, n); // pas membre du groupe
        membre(awa);
        membre(moussa);
    }

    @AfterEach
    void nettoyer() throws InterruptedException {
        Thread.sleep(300); // laisse finir les notifications en arrière-plan
        for (Long id : comptes) {
            jdbc.update("DELETE FROM evenement WHERE organisateur_id = ?", id);
            jdbc.update("DELETE FROM publication WHERE auteur_id = ?", id);
        }
        jdbc.update("DELETE FROM groupe WHERE id = ?", groupe.getId());
        for (Long id : comptes) {
            jdbc.update("DELETE FROM utilisateur WHERE id = ?", id);
        }
        jdbc.update("DELETE FROM formation WHERE id = ?", formation.getId());
        reset(notifications);
    }

    // ---------------------------------------------------------------- outils

    private Utilisateur compte(String prenom, Role role, StatutCompte statut, int n) {
        Utilisateur compte = utilisateurDepot.save(new Utilisateur("Notif", prenom,
                prenom.toLowerCase() + ".notif" + n + "@exemple.com", role, statut));
        comptes.add(compte.getId());
        return compte;
    }

    private void membre(Utilisateur compte) {
        jdbc.update("INSERT INTO membre_groupe (groupe_id, utilisateur_id, role, date_adhesion) VALUES (?, ?, 'MEMBRE', now())",
                groupe.getId(), compte.getId());
    }

    private static RequestPostProcessor connecte(Utilisateur compte) {
        return jwt().jwt(j -> j.subject(compte.getEmail()).claim("id", compte.getId())
                .claim("role", compte.getRole().name()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + compte.getRole().name()));
    }

    private Long categorie(String libelle) {
        return categorieDepot.findAllByOrderByOrdreAscIdAsc().stream().filter(c -> c.getLibelle().equals(libelle))
                .findFirst().orElseThrow().getId();
    }

    private Long publier(Utilisateur auteur, Long groupeId, String categorie) throws Exception {
        String json = mockMvc.perform(post("/publications").with(connecte(auteur))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"categorieId\":" + categorie(categorie) + ",\"groupeId\":" + groupeId
                        + ",\"texte\":\"Bonjour la promo\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }

    private Long commenter(Utilisateur auteur, Long publicationId, Long parentId, Long mention) throws Exception {
        String json = mockMvc.perform(post("/publications/{id}/commentaires", publicationId).with(connecte(auteur))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"texte\":\"Bonne idée\",\"parentId\":" + parentId + ",\"mentions\":"
                        + (mention == null ? "[]" : "[" + mention + "]") + "}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }

    private Long creerEvenement(LocalDateTime debut) throws Exception {
        String json = mockMvc.perform(post("/evenements").with(connecte(admin)).contentType(MediaType.APPLICATION_JSON)
                .content(evenement("Atelier Angular", debut, "https://visio.exemple.com/a")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }

    private String evenement(String titre, LocalDateTime debut, String lien) {
        return """
                {"titre":"%s","type":"ATELIER","debut":"%s","fin":"%s","format":"EN_LIGNE",
                 "lienVisio":"%s","groupeId":%d}
                """.formatted(titre, debut, debut.plusHours(2), lien, groupe.getId());
    }

    private void preference(Utilisateur compte, String champ, boolean valeur) throws Exception {
        mockMvc.perform(patch("/notifications/preferences").with(connecte(compte))
                .contentType(MediaType.APPLICATION_JSON).content("{\"" + champ + "\":" + valeur + "}"))
                .andExpect(status().isOk());
    }

    private long nombre(Utilisateur compte, String type) {
        return jdbc.queryForObject("SELECT count(*) FROM notification WHERE participant_id = ? AND type = ?",
                Long.class, compte.getId(), type);
    }

    /** Attend (10 s au plus) qu'il y ait au moins « attendu » notifications de ce type pour ce compte. */
    private void attendre(Utilisateur compte, String type, long attendu) throws InterruptedException {
        for (int i = 0; i < 200 && nombre(compte, type) < attendu; i++) {
            Thread.sleep(50);
        }
        assertThat(nombre(compte, type)).as("%s pour %s", type, compte.getPrenom()).isEqualTo(attendu);
    }

    private Map<String, Object> derniere(Utilisateur compte, String type) {
        return jdbc.queryForMap("SELECT * FROM notification WHERE participant_id = ? AND type = ? ORDER BY id DESC LIMIT 1",
                compte.getId(), type);
    }

    // -------------------------------------------------------------- commentaires

    @Test
    void unCommentaireNotifieLAuteurDeLaPublicationEtDuCommentaireUneSeuleFois() throws Exception {
        Long publication = publier(awa, groupe.getId(), "Entraide");
        Long commentaireDeMoussa = commenter(moussa, publication, null, null);
        attendre(awa, "COMMENTAIRE", 1);
        Map<String, Object> notification = derniere(awa, "COMMENTAIRE");
        assertThat(notification.get("utilisateur_lie_id")).isEqualTo(moussa.getId());
        assertThat(notification.get("publication_id")).isEqualTo(publication);
        assertThat(notification.get("commentaire_id")).isEqualTo(commentaireDeMoussa);
        assertThat(notification.get("groupe_id")).isEqualTo(groupe.getId());

        // Réponse d'Awa : Moussa (auteur du commentaire) est notifié, Awa jamais par elle-même
        commenter(awa, publication, commentaireDeMoussa, null);
        attendre(moussa, "COMMENTAIRE", 1);
        assertThat(nombre(awa, "COMMENTAIRE")).isEqualTo(1);

        // Réponse de l'admin : Moussa et Awa, une fois chacun
        commenter(admin, publication, commentaireDeMoussa, null);
        attendre(moussa, "COMMENTAIRE", 2);
        attendre(awa, "COMMENTAIRE", 2);

        // Awa est à la fois auteure de la publication et du commentaire principal : une seule notification
        Long commentaireDAwa = commenter(awa, publication, null, null);
        commenter(moussa, publication, commentaireDAwa, null);
        attendre(awa, "COMMENTAIRE", 3);
        Thread.sleep(200);
        assertThat(nombre(awa, "COMMENTAIRE")).isEqualTo(3);
    }

    @Test
    void unePersonneMentionneeDansUnCommentaireRecoitMentionEtPasCommentaire() throws Exception {
        Long publication = publier(awa, groupe.getId(), "Entraide");
        Long commentaireDeMoussa = commenter(moussa, publication, null, null);
        attendre(awa, "COMMENTAIRE", 1);

        // L'admin répond à Moussa en mentionnant Awa (auteure de la publication)
        Long reponse = commenter(admin, publication, commentaireDeMoussa, awa.getId());
        attendre(moussa, "COMMENTAIRE", 1); // même requête SQL que celle qui aurait notifié Awa
        attendre(awa, "MENTION", 1);
        assertThat(derniere(awa, "MENTION").get("commentaire_id")).isEqualTo(reponse);
        assertThat(nombre(awa, "COMMENTAIRE")).isEqualTo(1);
    }

    @Test
    void lesPreferencesCommentairesEtMentionsSontRespectees() throws Exception {
        preference(awa, "commentaires", false);
        preference(moussa, "mentions", false);
        Long publication = publier(awa, groupe.getId(), "Entraide");
        Long commentaire = commenter(moussa, publication, null, null);
        commenter(admin, publication, commentaire, moussa.getId());
        verify(notifications, timeout(5000).times(2)).commentaireAjoute(any());
        verify(notifications, timeout(5000)).mentionAjoutee(any());
        Thread.sleep(200);
        assertThat(nombre(awa, "COMMENTAIRE")).isZero();
        assertThat(nombre(moussa, "MENTION")).isZero();
        assertThat(nombre(moussa, "COMMENTAIRE")).isZero(); // mentionné : pas de COMMENTAIRE non plus
    }

    // ------------------------------------------------------------ publications

    @Test
    void uneNouvellePublicationSuitLaVisibiliteEtLaPreferenceSaufLesAnnonces() throws Exception {
        Utilisateur suspendu = compte("Suspendu", Role.PARTICIPANT, StatutCompte.SUSPENDU_INACTIF, NUMERO.get());
        membre(suspendu);
        preference(moussa, "publicationsGroupes", true);
        preference(issa, "publicationsGroupes", true);

        publier(awa, groupe.getId(), "Entraide");
        attendre(moussa, "NOUVELLE_PUBLICATION", 1);
        assertThat(nombre(issa, "NOUVELLE_PUBLICATION")).isZero(); // pas membre du groupe
        assertThat(nombre(awa, "NOUVELLE_PUBLICATION")).isZero(); // auteure, et préférence coupée par défaut

        // Annonce de l'ODC pour toute la communauté : tous les comptes actifs, même préférence coupée
        Long annonce = publier(admin, null, "Annonces ODC");
        attendre(awa, "NOUVELLE_PUBLICATION", 1);
        attendre(issa, "NOUVELLE_PUBLICATION", 1);
        attendre(moussa, "NOUVELLE_PUBLICATION", 2);
        assertThat(derniere(awa, "NOUVELLE_PUBLICATION").get("publication_id")).isEqualTo(annonce);
        assertThat(nombre(admin, "NOUVELLE_PUBLICATION")).isZero();
        assertThat(nombre(suspendu, "NOUVELLE_PUBLICATION")).isZero();
    }

    @Test
    void unEchecDeNotificationNAnnulePasLAction() throws Exception {
        preference(moussa, "publicationsGroupes", true);
        doThrow(new IllegalStateException("panne simulée")).when(notifications).publicationCreee(any());

        Long publication = publier(awa, groupe.getId(), "Entraide");
        verify(notifications, timeout(5000)).publicationCreee(any());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM publication WHERE id = ?", Long.class, publication))
                .isEqualTo(1);
        mockMvc.perform(get("/publications/{id}", publication).with(connecte(moussa))).andExpect(status().isOk());
        assertThat(nombre(moussa, "NOUVELLE_PUBLICATION")).isZero();

        // Les notifications suivantes fonctionnent toujours
        commenter(moussa, publication, null, null);
        attendre(awa, "COMMENTAIRE", 1);
    }

    // -------------------------------------------------------------- événements

    @Test
    void leCycleDUnEvenementNotifieLesBonnesPersonnes() throws Exception {
        preference(moussa, "evenements", false);
        Long evenement = creerEvenement(LocalDateTime.now().plusDays(5));
        attendre(awa, "NOUVEL_EVENEMENT", 1);
        assertThat(nombre(moussa, "NOUVEL_EVENEMENT")).isZero(); // préférence coupée
        assertThat(nombre(issa, "NOUVEL_EVENEMENT")).isZero(); // ne voit pas l'événement
        assertThat(nombre(admin, "NOUVEL_EVENEMENT")).isZero(); // auteur

        mockMvc.perform(post("/evenements/{id}/inscription", evenement).with(connecte(awa)))
                .andExpect(status().isCreated());
        attendre(awa, "INSCRIPTION_EVENEMENT", 1);
        mockMvc.perform(get("/notifications").param("categorie", "EVENEMENTS").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].type").value("INSCRIPTION_EVENEMENT"))
                .andExpect(jsonPath("$.content[0].lienVisio").value("https://visio.exemple.com/a"))
                .andExpect(jsonPath("$.content[0].evenement.titre").value("Atelier Angular"))
                .andExpect(jsonPath("$.content[0].personne.email").doesNotExist())
                .andExpect(jsonPath("$.content[1].type").value("NOUVEL_EVENEMENT"))
                .andExpect(jsonPath("$.content[1].lienVisio").doesNotExist());

        // Nouveau lien Visio : les inscrits sont prévenus
        mockMvc.perform(put("/evenements/{id}", evenement).with(connecte(admin)).contentType(MediaType.APPLICATION_JSON)
                .content(evenement("Atelier Angular", LocalDateTime.now().plusDays(5).withNano(0),
                        "https://visio.exemple.com/b")))
                .andExpect(status().isOk());
        attendre(awa, "EVENEMENT_MODIFIE", 1);

        // Annulation : la notification garde le titre, sans lien vers l'événement
        mockMvc.perform(delete("/evenements/{id}", evenement).with(connecte(admin))).andExpect(status().isNoContent());
        attendre(awa, "EVENEMENT_ANNULE", 1);
        mockMvc.perform(get("/notifications").param("categorie", "EVENEMENTS").with(connecte(awa)))
                .andExpect(jsonPath("$.content[0].type").value("EVENEMENT_ANNULE"))
                .andExpect(jsonPath("$.content[0].evenement.titre").value("Atelier Angular"))
                .andExpect(jsonPath("$.content[0].evenement.id").doesNotExist())
                .andExpect(jsonPath("$.content[1].type").value("EVENEMENT_MODIFIE"));

        // Le compteur et « Tout marquer comme lu » couvrent tous les types
        mockMvc.perform(get("/notifications/non-lues").with(connecte(awa)))
                .andExpect(jsonPath("$.nombre").value(4));
        mockMvc.perform(post("/notifications/tout-lire").with(connecte(awa))).andExpect(jsonPath("$.nombre").value(4));
        mockMvc.perform(get("/notifications/non-lues").with(connecte(awa))).andExpect(jsonPath("$.nombre").value(0));
    }

    @Test
    void leRappelPart24hAvantUneSeuleFois() throws Exception {
        LocalDateTime maintenant = LocalDateTime.now();
        Long evenement = creerEvenement(maintenant.plusDays(2));
        mockMvc.perform(post("/evenements/{id}/inscription", evenement).with(connecte(awa)))
                .andExpect(status().isCreated());

        notifications.envoyerRappelsEvenements(maintenant);
        assertThat(nombre(awa, "RAPPEL_EVENEMENT")).isZero(); // plus de 24 h avant

        notifications.envoyerRappelsEvenements(maintenant.plusDays(1).plusHours(1));
        assertThat(nombre(awa, "RAPPEL_EVENEMENT")).isEqualTo(1);
        notifications.envoyerRappelsEvenements(maintenant.plusDays(1).plusHours(2));
        assertThat(nombre(awa, "RAPPEL_EVENEMENT")).isEqualTo(1); // jamais deux fois
    }

    @Test
    void pasDeRappelPourUneInscriptionFaiteMoinsDe24hAvantSaufApresUnChangementDHeure() throws Exception {
        LocalDateTime maintenant = LocalDateTime.now();
        Long evenement = creerEvenement(maintenant.plusHours(10));
        mockMvc.perform(post("/evenements/{id}/inscription", evenement).with(connecte(moussa)))
                .andExpect(status().isCreated());
        attendre(moussa, "INSCRIPTION_EVENEMENT", 1); // la confirmation suffit

        notifications.envoyerRappelsEvenements(maintenant.plusMinutes(1));
        assertThat(nombre(moussa, "RAPPEL_EVENEMENT")).isZero();

        // L'événement est repoussé de 3 jours : la règle s'applique avec la nouvelle heure
        LocalDateTime nouveauDebut = maintenant.plusDays(3).withNano(0);
        mockMvc.perform(put("/evenements/{id}", evenement).with(connecte(admin)).contentType(MediaType.APPLICATION_JSON)
                .content(evenement("Atelier Angular", nouveauDebut, "https://visio.exemple.com/a")))
                .andExpect(status().isOk());
        notifications.envoyerRappelsEvenements(maintenant.plusHours(1));
        assertThat(nombre(moussa, "RAPPEL_EVENEMENT")).isZero(); // encore plus de 24 h avant
        notifications.envoyerRappelsEvenements(nouveauDebut.minusHours(20));
        assertThat(nombre(moussa, "RAPPEL_EVENEMENT")).isEqualTo(1);
    }

    // ------------------------------------------------------------ signalements

    @Test
    void lAuteurDUnSignalementEstPrevenuDeSonTraitement() throws Exception {
        String json = mockMvc.perform(post("/signalements").with(connecte(awa)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"membreId\":" + moussa.getId() + ",\"motif\":\"Propos déplacés\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Long signalement = ((Number) JsonPath.read(json, "$.id")).longValue();

        mockMvc.perform(patch("/signalements/{id}", signalement).with(connecte(admin))
                .contentType(MediaType.APPLICATION_JSON).content("{\"supprimerMessage\":false}"))
                .andExpect(status().isOk());
        attendre(awa, "SIGNALEMENT_TRAITE", 1);
        assertThat(derniere(awa, "SIGNALEMENT_TRAITE").get("signalement_id")).isEqualTo(signalement);
        assertThat(nombre(moussa, "SIGNALEMENT_TRAITE")).isZero();
        jdbc.update("DELETE FROM signalement WHERE id = ?", signalement);
    }
}
