package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.odc.backend.depot.CategoriePublicationDepot;
import com.odc.backend.depot.EvenementDepot;
import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.MembreGroupeDepot;
import com.odc.backend.depot.OffreDepot;
import com.odc.backend.entite.CategoriePublication;
import com.odc.backend.entite.Evenement;
import com.odc.backend.entite.FormatEvenement;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.MembreGroupe;
import com.odc.backend.entite.Offre;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.RoleGroupe;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.TypeEvenement;
import com.odc.backend.entite.TypeOffre;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.service.ServiceAuthentification;
import com.odc.backend.service.ServiceAuthentification.SessionOuverte;

import jakarta.servlet.http.Cookie;

/**
 * Lot 14, étape A (sans migration) : profil public enrichi, compteurs et tri des
 * offres, rôle du contact et « tout marquer comme lu » dans la messagerie, dernier
 * commentaire du fil, organisateur dans les listes d'événements, tri des
 * commentaires et « Se souvenir de moi ».
 */
@AncienComportement // lot 13 : groupes de messagerie et e-mails d'offres activés
class PrototypeLot14ATest extends BaseMessagerieTest {

    private static final String COOKIE = "jeton_renouvellement";
    private static final String MOT_DE_PASSE = "MotDePasse2026";

    @Autowired
    private PasswordEncoder encodeur;
    @Autowired
    private ServiceAuthentification serviceAuthentification;
    @Autowired
    private GroupeDepot groupeDepot;
    @Autowired
    private MembreGroupeDepot membreDepot;
    @Autowired
    private OffreDepot offreDepot;
    @Autowired
    private CategoriePublicationDepot categorieDepot;
    @Autowired
    private EvenementDepot evenementDepot;

    // ------------------------------------------------------------ outils

    private Groupe groupe(String intitule) {
        return groupeDepot.saveAndFlush(new Groupe(formation("Formation " + intitule), intitule, null,
                LocalDateTime.now()));
    }

    private void membre(Groupe groupe, Utilisateur utilisateur, RoleGroupe role) {
        membreDepot.saveAndFlush(new MembreGroupe(groupe, utilisateur, role, LocalDateTime.now()));
    }

    private Long entraide() {
        return categorieDepot.findAllByOrderByOrdreAscIdAsc().stream()
                .filter(c -> c.getLibelle().equals("Entraide")).map(CategoriePublication::getId).findFirst()
                .orElseThrow();
    }

    private long publier(Utilisateur qui, Long groupeId) throws Exception {
        return id(mockMvc.perform(post("/publications").with(connecte(qui)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"categorieId\":" + entraide() + ",\"groupeId\":" + groupeId + ",\"texte\":\"Bonjour\"}"))
                .andExpect(status().isCreated()));
    }

    private long commenter(Utilisateur qui, long publicationId, String texte) throws Exception {
        return id(mockMvc.perform(post("/publications/{id}/commentaires", publicationId).with(connecte(qui))
                .contentType(MediaType.APPLICATION_JSON).content("{\"texte\":\"" + texte + "\"}"))
                .andExpect(status().isCreated()));
    }

    private long conversationPrivee(Utilisateur moi, Utilisateur autre) throws Exception {
        return id(mockMvc.perform(post("/messagerie/conversations/privees").with(connecte(moi))
                .contentType(MediaType.APPLICATION_JSON).content("{\"utilisateurId\":" + autre.getId() + "}")));
    }

    private long envoyer(Utilisateur moi, long conversationId, String contenu) throws Exception {
        return id(mockMvc.perform(post("/messagerie/conversations/{id}/messages", conversationId).with(connecte(moi))
                .contentType(MediaType.APPLICATION_JSON).content("{\"contenu\":\"" + contenu + "\"}"))
                .andExpect(status().isCreated()));
    }

    private Offre offre(Formation formation, Utilisateur auteur, TypeOffre type, String titre,
            LocalDateTime datePublication, LocalDateTime dateLimite) {
        Offre offre = new Offre(titre, "Orange", type, "Description", "Java", "rh@exemple.com", auteur);
        offre.getFormations().add(formation);
        offre = offreDepot.saveAndFlush(offre);
        jdbc.update("UPDATE offre SET date_publication = ?, date_limite = ? WHERE id = ?", datePublication,
                dateLimite, offre.getId());
        return offre;
    }

    private static long id(ResultActions resultat) throws Exception {
        Number id = JsonPath.read(resultat.andReturn().getResponse().getContentAsString(), "$.id");
        return id.longValue();
    }

    private Utilisateur compteAvecMotDePasse(String prenom) {
        Utilisateur utilisateur = new Utilisateur("Kaboré", prenom, prenom.toLowerCase() + "@exemple.com",
                Role.PARTICIPANT, StatutCompte.ACTIF);
        utilisateur.setMotDePasse(encodeur.encode(MOT_DE_PASSE));
        return utilisateurDepot.saveAndFlush(utilisateur);
    }

    private ResultActions connexion(String email, String seSouvenir) throws Exception {
        return mockMvc.perform(post("/auth/connexion").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"motDePasse\":\"" + MOT_DE_PASSE + "\""
                        + (seSouvenir == null ? "" : ",\"seSouvenirDeMoi\":" + seSouvenir) + "}"));
    }

    /** Dates de fin des jetons de renouvellement encore utilisables de ce compte. */
    private List<LocalDateTime> finsDesJetons(Utilisateur utilisateur) {
        entityManager.flush();
        return jdbc.queryForList("SELECT date_expiration FROM jeton WHERE utilisateur_id = ? "
                + "AND type = 'RAFRAICHISSEMENT' AND utilise = false", LocalDateTime.class, utilisateur.getId());
    }

    // ------------------------------------------------- Se souvenir de moi

    @Test
    void sansSeSouvenirDeMoiLeCookieEstUnCookieDeSessionEtLeJetonDure12Heures() throws Exception {
        Utilisateur awa = compteAvecMotDePasse("Awa");

        Cookie cookie = connexion("awa@exemple.com", "false").andExpect(status().isOk())
                .andExpect(cookie().exists(COOKIE))
                .andExpect(cookie().maxAge(COOKIE, -1))
                .andExpect(cookie().httpOnly(COOKIE, true))
                .andExpect(cookie().secure(COOKIE, true))
                .andReturn().getResponse().getCookie(COOKIE);

        assertThat(cookie.getValue()).startsWith("s.");
        assertThat(finsDesJetons(awa)).singleElement()
                .satisfies(fin -> assertThat(fin).isCloseTo(LocalDateTime.now().plusHours(12), within(2, ChronoUnit.MINUTES)));
    }

    @Test
    void leRenouvellementGardeLaDateDeFinDOrigineEtNeDevientJamais7Jours() throws Exception {
        Utilisateur awa = compteAvecMotDePasse("Awa");
        Cookie premier = connexion("awa@exemple.com", "false").andReturn().getResponse().getCookie(COOKIE);
        LocalDateTime finDOrigine = finsDesJetons(awa).get(0);

        Cookie second = mockMvc.perform(post("/auth/renouvellement").cookie(premier)).andExpect(status().isOk())
                .andExpect(cookie().maxAge(COOKIE, -1))
                .andReturn().getResponse().getCookie(COOKIE);
        Cookie troisieme = mockMvc.perform(post("/auth/renouvellement").cookie(second)).andExpect(status().isOk())
                .andExpect(cookie().maxAge(COOKIE, -1))
                .andReturn().getResponse().getCookie(COOKIE);

        // Toujours une session courte, avec exactement la même date de fin
        assertThat(troisieme.getValue()).startsWith("s.");
        assertThat(finsDesJetons(awa)).containsExactly(finDOrigine);
        // L'ancien jeton ne sert plus
        mockMvc.perform(post("/auth/renouvellement").cookie(premier)).andExpect(status().isUnauthorized());
    }

    @Test
    void uneSessionCourteArriveeASaFinNeSeRenouvellePlus() throws Exception {
        Utilisateur awa = compteAvecMotDePasse("Awa");
        Cookie cookie = connexion("awa@exemple.com", "false").andReturn().getResponse().getCookie(COOKIE);
        synchroniser();
        jdbc.update("UPDATE jeton SET date_expiration = ? WHERE utilisateur_id = ?",
                LocalDateTime.now().minusMinutes(1), awa.getId());

        mockMvc.perform(post("/auth/renouvellement").cookie(cookie)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Votre session a expiré : reconnectez-vous."));
    }

    @Test
    void sansLeChampOuAvecTrueLaSessionDure7JoursCommeAvant() throws Exception {
        Utilisateur awa = compteAvecMotDePasse("Awa");

        Cookie sansChamp = connexion("awa@exemple.com", null).andExpect(cookie().maxAge(COOKIE, 7 * 24 * 3600))
                .andReturn().getResponse().getCookie(COOKIE);
        connexion("awa@exemple.com", "true").andExpect(cookie().maxAge(COOKIE, 7 * 24 * 3600));

        assertThat(sansChamp.getValue()).doesNotStartWith("s.");
        assertThat(finsDesJetons(awa)).hasSize(2).allSatisfy(fin -> assertThat(fin)
                .isCloseTo(LocalDateTime.now().plusDays(7), within(2, ChronoUnit.MINUTES)));
        // Le renouvellement d'une session de 7 jours reste de 7 jours
        mockMvc.perform(post("/auth/renouvellement").cookie(sansChamp))
                .andExpect(cookie().maxAge(COOKIE, 7 * 24 * 3600));
    }

    @Test
    void laConnexionAutomatiqueApresUneInscriptionOuvreUneSessionCourte() {
        Utilisateur awa = participant("Awa");

        SessionOuverte session = serviceAuthentification.ouvrirSessionApresInscription(awa.getId());

        assertThat(session.cookieDeSession()).isTrue();
        assertThat(session.jetonRenouvellement()).startsWith("s.");
        assertThat(finsDesJetons(awa)).singleElement()
                .satisfies(fin -> assertThat(fin).isCloseTo(LocalDateTime.now().plusHours(12), within(2, ChronoUnit.MINUTES)));
    }

    // ------------------------------------------------------ profil public

    @Test
    void leProfilDonneLeRoleAfficheLesContributionsVisiblesEtLesGroupes() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        Utilisateur kadi = participant("Kadi");
        Utilisateur suspendu = utilisateur("Sali", "Suspendu", Role.PARTICIPANT, StatutCompte.SUSPENDU_INACTIF);
        Groupe commun = groupe("Full Stack 2026");
        Groupe autre = groupe("Data 2026");
        membre(commun, awa, RoleGroupe.MEMBRE);
        membre(commun, ben, RoleGroupe.FORMATEUR_REFERENT);
        membre(commun, kadi, RoleGroupe.MEMBRE);
        membre(commun, suspendu, RoleGroupe.MEMBRE);
        membre(autre, ben, RoleGroupe.MEMBRE);
        publier(ben, commun.getId());
        publier(ben, autre.getId()); // Awa ne voit pas ce groupe : non comptée pour elle

        mockMvc.perform(get("/membres/{id}", ben.getId()).with(connecte(awa))).andExpect(status().isOk())
                .andExpect(jsonPath("$.roleAffiche").value("FORMATEUR_REFERENT"))
                .andExpect(jsonPath("$.libelleRole").value("Formateur référent"))
                .andExpect(jsonPath("$.nombreContributions").value(1))
                .andExpect(jsonPath("$.nombreGroupes").value(2))
                .andExpect(jsonPath("$.groupesCommuns.length()").value(1))
                .andExpect(jsonPath("$.groupesCommuns[0].role").value("FORMATEUR_REFERENT"))
                // Le compte suspendu ne compte pas
                .andExpect(jsonPath("$.groupesCommuns[0].nombreMembres").value(3));
        // L'admin voit toutes les contributions
        mockMvc.perform(get("/membres/{id}", ben.getId()).with(connecte(admin("Chef"))))
                .andExpect(jsonPath("$.nombreContributions").value(2));
    }

    @Test
    void unAdministrateurEstAfficheAdministrateurSansGroupe() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur chef = admin("Chef");

        mockMvc.perform(get("/membres/{id}", chef.getId()).with(connecte(awa)))
                .andExpect(jsonPath("$.roleAffiche").value("ADMINISTRATEUR"))
                .andExpect(jsonPath("$.libelleRole").value("Administrateur"))
                .andExpect(jsonPath("$.nombreContributions").value(0))
                .andExpect(jsonPath("$.nombreGroupes").value(0));
    }

    // ------------------------------------------------------------ offres

    @Test
    void lesCompteursDesOffresDonnentLeNombreParTypeAvecLesFiltresDeLaListe() throws Exception {
        Utilisateur chef = admin("Chef");
        Utilisateur awa = participant("Awa");
        Formation web = formation("Web compteurs");
        LocalDateTime maintenant = LocalDateTime.now();
        offre(web, chef, TypeOffre.STAGE, "Stage A", maintenant.minusDays(1), null);
        offre(web, chef, TypeOffre.STAGE, "Stage B", maintenant.minusDays(2), null);
        offre(web, chef, TypeOffre.EMPLOI, "Emploi", maintenant.minusDays(3), null);
        offre(web, chef, TypeOffre.FORMATION, "Expirée", maintenant.minusDays(4), maintenant.minusDays(1));

        mockMvc.perform(get("/offres/compteurs").param("formation", web.getId().toString()).with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tous").value(3))
                .andExpect(jsonPath("$.stage").value(2))
                .andExpect(jsonPath("$.emploi").value(1))
                .andExpect(jsonPath("$.formation").value(0))
                .andExpect(jsonPath("$.autre").value(0));
        // Même total que la liste avec les mêmes filtres
        mockMvc.perform(get("/offres").param("formation", web.getId().toString()).with(connecte(awa)))
                .andExpect(jsonPath("$.totalElements").value(3));
        // Mêmes droits que la liste : le filtre de statut est réservé à l'ADMIN
        mockMvc.perform(get("/offres/compteurs").param("statut", "CLOTUREE").with(connecte(awa)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/offres/compteurs")).andExpect(status().isUnauthorized());
    }

    @Test
    void leTriParDateLimiteMetLaPlusProcheDAbordEtLesOffresSansDateALaFin() throws Exception {
        Utilisateur chef = admin("Chef");
        Utilisateur awa = participant("Awa");
        Formation web = formation("Web tri");
        LocalDateTime maintenant = LocalDateTime.now();
        offre(web, chef, TypeOffre.STAGE, "Sans date", maintenant.minusHours(1), null);
        offre(web, chef, TypeOffre.STAGE, "Dans 10 jours", maintenant.minusDays(5), maintenant.plusDays(10));
        offre(web, chef, TypeOffre.STAGE, "Dans 2 jours", maintenant.minusDays(9), maintenant.plusDays(2));

        mockMvc.perform(get("/offres").param("formation", web.getId().toString()).param("tri", "DATE_LIMITE")
                .with(connecte(awa))).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].titre").value(Matchers.contains("Dans 2 jours", "Dans 10 jours",
                        "Sans date")));
        // Par défaut (et avec RECENTES) : la plus récente d'abord, comme avant
        mockMvc.perform(get("/offres").param("formation", web.getId().toString()).with(connecte(awa)))
                .andExpect(jsonPath("$.content[*].titre").value(Matchers.contains("Sans date", "Dans 10 jours",
                        "Dans 2 jours")));
        mockMvc.perform(get("/offres").param("formation", web.getId().toString()).param("tri", "RECENTES")
                .with(connecte(awa)))
                .andExpect(jsonPath("$.content[0].titre").value("Sans date"));
        mockMvc.perform(get("/offres").param("tri", "POPULAIRES").with(connecte(awa)))
                .andExpect(status().isBadRequest());
    }

    // --------------------------------------------------------- messagerie

    @Test
    void laListeDesConversationsDonneLeRoleAfficheDuContact() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        Utilisateur chef = admin("Chef");
        Formation web = formation("Web roles");
        formationValidee(awa, web);
        formationValidee(ben, web);
        Groupe promo = groupeDepot.saveAndFlush(new Groupe(web, "Web 2026", null, LocalDateTime.now()));
        membre(promo, ben, RoleGroupe.MODERATEUR);
        long avecBen = conversationPrivee(awa, ben);
        envoyer(awa, avecBen, "Salut Ben");
        long avecChef = conversationPrivee(chef, awa);
        envoyer(chef, avecChef, "Bienvenue");

        String json = mockMvc.perform(get("/messagerie/conversations").with(connecte(awa)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<List<String>>read(json, "$.content[?(@.id == " + avecBen + ")].roleAffiche"))
                .containsExactly("MODERATEUR");
        assertThat(JsonPath.<List<String>>read(json, "$.content[?(@.id == " + avecBen + ")].libelleRole"))
                .containsExactly("Modérateur");
        assertThat(JsonPath.<List<String>>read(json, "$.content[?(@.id == " + avecChef + ")].roleAffiche"))
                .containsExactly("ADMINISTRATEUR");
        // Un groupe n'a pas de rôle de contact
        assertThat(JsonPath.<List<Object>>read(json, "$.content[?(@.type == 'GROUPE')].roleAffiche"))
                .containsOnlyNulls();
    }

    @Test
    void toutMarquerCommeLuVideLesNonLusDeToutesSesConversations() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        Utilisateur kadi = participant("Kadi");
        Utilisateur chef = admin("Chef");
        Formation web = formation("Web lus");
        formationValidee(awa, web);
        formationValidee(ben, web);
        formationValidee(kadi, web);
        long groupeWeb = conversationDepot.findAll().stream()
                .filter(c -> !c.estPrivee() && c.getFormation().getId().equals(web.getId())).findFirst()
                .orElseThrow().getId();
        long avecBen = conversationPrivee(ben, awa);
        envoyer(ben, avecBen, "Un");
        envoyer(ben, avecBen, "Deux");
        long avecChef = conversationPrivee(chef, awa);
        envoyer(chef, avecChef, "Trois");
        envoyer(ben, groupeWeb, "Quatre");
        envoyer(awa, groupeWeb, "Ma réponse");
        envoyer(ben, groupeWeb, "Cinq");
        // Son propre message compte comme lu : dans le groupe, seul « Cinq » est non lu pour Awa
        mockMvc.perform(get("/messagerie/non-lus").with(connecte(awa))).andExpect(jsonPath("$.nombre").value(4));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification WHERE participant_id = ? AND lue = false "
                + "AND conversation_id IS NOT NULL", Long.class, awa.getId())).isEqualTo(2);

        mockMvc.perform(post("/messagerie/tout-lire").with(connecte(awa))).andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value(3));

        mockMvc.perform(get("/messagerie/non-lus").with(connecte(awa))).andExpect(jsonPath("$.nombre").value(0));
        mockMvc.perform(get("/messagerie/conversations").with(connecte(awa)))
                .andExpect(jsonPath("$.content[*].nonLus").value(Matchers.everyItem(Matchers.is(0))));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification WHERE participant_id = ? AND lue = false "
                + "AND conversation_id IS NOT NULL", Long.class, awa.getId())).isZero();
        // Les non-lus des autres ne changent pas ; un second appel ne fait rien de plus
        mockMvc.perform(get("/messagerie/non-lus").with(connecte(kadi))).andExpect(jsonPath("$.nombre").value(3));
        mockMvc.perform(post("/messagerie/tout-lire").with(connecte(awa))).andExpect(jsonPath("$.nombre").value(0));
        mockMvc.perform(post("/messagerie/tout-lire")).andExpect(status().isUnauthorized());
    }

    // --------------------------------------------------------------- fil

    @Test
    void chaquePublicationDuFilDonneSonDernierCommentaire() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        Groupe promo = groupe("Promo fil");
        membre(promo, awa, RoleGroupe.MEMBRE);
        membre(promo, ben, RoleGroupe.MEMBRE);
        long sans = publier(awa, promo.getId());
        long avec = publier(awa, promo.getId());
        commenter(awa, avec, "Premier");
        String long160 = "x".repeat(160);
        long dernier = commenter(ben, avec, long160);
        long supprime = commenter(awa, avec, "Supprimé ensuite");
        jdbc.update("UPDATE commentaire SET date_creation = date_creation + interval '1 minute' WHERE id = ?",
                supprime);
        jdbc.update("UPDATE commentaire SET supprime_le = now() WHERE id = ?", supprime);

        String json = mockMvc.perform(get("/publications").param("groupe", promo.getId().toString())
                .with(connecte(awa))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<List<Object>>read(json, "$.content[?(@.id == " + sans + ")].dernierCommentaire"))
                .containsOnlyNulls();
        assertThat(JsonPath.<List<Number>>read(json,
                "$.content[?(@.id == " + avec + ")].dernierCommentaire.id")).containsExactly((int) dernier);
        assertThat(JsonPath.<List<String>>read(json,
                "$.content[?(@.id == " + avec + ")].dernierCommentaire.auteur.prenom")).containsExactly("Ben");
        assertThat(JsonPath.<List<String>>read(json,
                "$.content[?(@.id == " + avec + ")].dernierCommentaire.extrait"))
                .containsExactly("x".repeat(149) + "…");
        assertThat(json).doesNotContain("@exemple.com");
    }

    // -------------------------------------------------------- événements

    @Test
    void lesListesDEvenementsDonnentLOrganisateurEtSonRoleDansLeGroupe() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        Utilisateur chef = admin("Chef");
        Groupe promo = groupe("Promo événements");
        membre(promo, awa, RoleGroupe.MEMBRE);
        membre(promo, ben, RoleGroupe.FORMATEUR);
        LocalDateTime debut = LocalDateTime.now().plusDays(2).truncatedTo(ChronoUnit.MINUTES);
        evenement("Atelier de Ben", ben, promo, debut);
        evenement("Rencontre ODC", chef, null, debut.plusHours(3));

        mockMvc.perform(get("/evenements/a-venir").param("limite", "5").param("groupe", promo.getId().toString())
                .with(connecte(awa))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].titre").value("Atelier de Ben"))
                .andExpect(jsonPath("$[0].organisateur.prenom").value("Ben"))
                .andExpect(jsonPath("$[0].organisateur.role").value("PARTICIPANT"))
                .andExpect(jsonPath("$[0].organisateur.roleGroupe").value("FORMATEUR"));
        String json = mockMvc.perform(get("/evenements").param("mois", debut.toLocalDate().toString().substring(0, 7))
                .with(connecte(awa))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(json, "$[?(@.titre == 'Rencontre ODC')].organisateur.role"))
                .containsExactly("ADMIN");
        assertThat(JsonPath.<List<Object>>read(json, "$[?(@.titre == 'Rencontre ODC')].organisateur.roleGroupe"))
                .containsOnlyNulls();
        assertThat(json).doesNotContain("@exemple.com");
    }

    private Evenement evenement(String titre, Utilisateur organisateur, Groupe groupe, LocalDateTime debut) {
        Evenement evenement = new Evenement(organisateur, LocalDateTime.now());
        evenement.setTitre(titre);
        evenement.setType(TypeEvenement.ATELIER);
        evenement.setDebut(debut);
        evenement.setFin(debut.plusHours(2));
        evenement.setFormat(FormatEvenement.PRESENTIEL);
        evenement.setLieu("ODC Dakar");
        evenement.setGroupe(groupe);
        return evenementDepot.saveAndFlush(evenement);
    }

    // ------------------------------------------------------- commentaires

    @Test
    void lesCommentairesSeTrientParDateOuParPopularite() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        Utilisateur kadi = participant("Kadi");
        Groupe promo = groupe("Promo tri");
        membre(promo, awa, RoleGroupe.MEMBRE);
        membre(promo, ben, RoleGroupe.MEMBRE);
        membre(promo, kadi, RoleGroupe.MEMBRE);
        long publication = publier(awa, promo.getId());
        long ancien = commenter(awa, publication, "Ancien");
        long populaire = commenter(ben, publication, "Populaire");
        long recent = commenter(kadi, publication, "Récent");
        jdbc.update("UPDATE commentaire SET date_creation = now() - interval '3 hour' WHERE id = ?", ancien);
        jdbc.update("UPDATE commentaire SET date_creation = now() - interval '2 hour' WHERE id = ?", populaire);
        jdbc.update("UPDATE commentaire SET date_creation = now() - interval '1 hour' WHERE id = ?", recent);
        jdbc.update("INSERT INTO reaction_commentaire (commentaire_id, utilisateur_id, date_reaction) "
                + "VALUES (?, ?, now()), (?, ?, now()) ON CONFLICT DO NOTHING",
                populaire, awa.getId(), populaire, kadi.getId());
        jdbc.update("INSERT INTO reaction_commentaire (commentaire_id, utilisateur_id, date_reaction) "
                + "VALUES (?, ?, now()) ON CONFLICT DO NOTHING", ancien, ben.getId());

        mockMvc.perform(get("/publications/{id}/commentaires", publication).with(connecte(awa)))
                .andExpect(jsonPath("$.content[*].texte").value(Matchers.contains("Récent", "Populaire", "Ancien")));
        mockMvc.perform(get("/publications/{id}/commentaires", publication).param("tri", "ANCIENS")
                .with(connecte(awa)))
                .andExpect(jsonPath("$.content[*].texte").value(Matchers.contains("Ancien", "Populaire", "Récent")));
        mockMvc.perform(get("/publications/{id}/commentaires", publication).param("tri", "POPULAIRES")
                .with(connecte(awa)))
                .andExpect(jsonPath("$.content[*].texte").value(Matchers.contains("Populaire", "Ancien", "Récent")));
        mockMvc.perform(get("/publications/{id}/commentaires", publication).param("tri", "AU_HASARD")
                .with(connecte(awa))).andExpect(status().isBadRequest());
    }
}
