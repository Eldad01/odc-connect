package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.MembreGroupeDepot;
import com.odc.backend.entite.CategoriePublication;
import com.odc.backend.entite.Commentaire;
import com.odc.backend.entite.Conversation;
import com.odc.backend.entite.DemandeAdhesion;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.MembreGroupe;
import com.odc.backend.entite.Message;
import com.odc.backend.entite.Publication;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.RoleGroupe;
import com.odc.backend.entite.Signalement;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.service.ServiceJournalAdmin;

/**
 * Journal des actions des administrateurs (lot 11 bis) : chaque route d'écriture
 * réservée à l'ADMIN laisse exactement une trace ; une action refusée, ou faite
 * par quelqu'un qui n'est pas administrateur, n'en laisse aucune.
 */
@AncienComportement // lot 13 : groupes de messagerie et e-mails d'offres activés
class JournalAdminTest extends BaseMessagerieTest {

    @Autowired
    private GroupeDepot groupeDepot;
    @Autowired
    private MembreGroupeDepot membreDepot;
    @Autowired
    private ServiceJournalAdmin serviceJournal;

    private Utilisateur chef;
    private Formation web;

    @BeforeEach
    void preparer() {
        chef = admin("Chef");
        web = formation("Développement web");
    }

    // ------------------------------------------------------------ comptes

    @Test
    void inscrireUnParticipantEstTrace() throws Exception {
        String reponse = ecrire(post("/participants"), "{\"nom\":\"Kaboré\",\"prenom\":\"Awa\","
                + "\"email\":\"awa.k@exemple.com\",\"formationId\":" + web.getId() + ",\"statut\":\"TERMINEE\"}",
                status().isCreated());

        long id = id(reponse, "$.id");
        uneSeuleTrace("PARTICIPANT_INSCRIT", "UTILISATEUR", id,
                Map.of("formationId", web.getId().intValue(), "compteCree", true));
        assertThat(detailTexte()).doesNotContain("awa.k@exemple.com");
    }

    @Test
    void suspendreEtReactiverUnCompteSontTraces() throws Exception {
        Utilisateur awa = participant("Awa");
        ecrire(patch("/participants/{id}/statut", awa.getId()), "{\"statut\":\"SUSPENDU_INACTIF\"}", status().isOk());
        ecrire(patch("/participants/{id}/statut", awa.getId()), "{\"statut\":\"ACTIF\"}", status().isOk());

        assertThat(actions()).containsExactly("COMPTE_SUSPENDU", "COMPTE_REACTIVE");
        assertThat(cibles()).containsOnly(awa.getId());
    }

    @Test
    void reinitialiserLeMotDePasseEtRenvoyerLInvitationSontTraces() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = utilisateur("Ben", "Participant", Role.PARTICIPANT, StatutCompte.INVITATION_ENVOYEE);
        mockMvc.perform(post("/participants/{id}/reinitialisation-mot-de-passe", awa.getId()).with(connecte(chef)))
                .andExpect(status().is2xxSuccessful());
        mockMvc.perform(post("/participants/{id}/invitation", ben.getId()).with(connecte(chef)))
                .andExpect(status().is2xxSuccessful());

        assertThat(actions()).containsExactly("MOT_DE_PASSE_REINITIALISE", "INVITATION_RENVOYEE");
        assertThat(cibles()).containsExactly(awa.getId(), ben.getId());
    }

    @Test
    void importerDesParticipantsLaisseUneTraceAvecLesNombres() throws Exception {
        String csv = "nom;prenom;email;formation;statut\n"
                + "Kaboré;Awa;awa.import@exemple.com;Développement web;TERMINEE\n"
                + "Sawadogo;Ben;pas-une-adresse;Développement web;TERMINEE\n";
        mockMvc.perform(multipart("/participants/importation").file(new MockMultipartFile("fichier",
                "participants.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8))).with(connecte(chef)))
                .andExpect(status().isOk());

        uneSeuleTrace("PARTICIPANTS_IMPORTES", "IMPORTATION", null,
                Map.of("inscrits", 1, "parcoursAjoutes", 0, "rejetes", 1));
    }

    @Test
    void validerEtRefuserUnePeriodeSontTraces() throws Exception {
        Utilisateur awa = participant("Awa");
        formationEnAttente(awa, web);
        formationEnAttente(awa, formation("Data et IA"));
        List<Long> periodes = jdbc.queryForList("SELECT pp.id FROM periode_parcours pp JOIN parcours p "
                + "ON p.id = pp.parcours_id WHERE p.participant_id = ? ORDER BY pp.id", Long.class, awa.getId());

        ecrire(patch("/periodes/{id}/verification", periodes.get(0)), "{\"verification\":\"VALIDE\"}",
                status().isOk());
        ecrire(patch("/periodes/{id}/verification", periodes.get(1)),
                "{\"verification\":\"REFUSE\",\"motifRefus\":\"Attestation illisible.\"}", status().isOk());

        assertThat(actions()).containsExactly("PERIODE_VALIDEE", "PERIODE_REFUSEE");
        assertThat(cibles()).containsExactlyElementsOf(periodes);
        assertThat(detailTexte()).doesNotContain("illisible");
    }

    // ------------------------------------------------------------ formations et offres

    @Test
    void creerModifierEtSupprimerUneFormationSontTraces() throws Exception {
        long id = id(ecrire(post("/formations"), "{\"intitule\":\"Robotique\"}", status().isCreated()), "$.id");
        ecrire(put("/formations/{id}", id), "{\"intitule\":\"Robotique avancée\"}", status().isOk());
        mockMvc.perform(delete("/formations/{id}", id).with(connecte(chef))).andExpect(status().isNoContent());

        assertThat(actions()).containsExactly("FORMATION_CREEE", "FORMATION_MODIFIEE", "FORMATION_SUPPRIMEE");
        assertThat(cibles()).containsOnly(id);
    }

    @Test
    void uneActionRefuseeNeLaisseAucuneTrace() throws Exception {
        groupe("Full Stack 2026");

        mockMvc.perform(delete("/formations/{id}", web.getId()).with(connecte(chef)))
                .andExpect(status().isConflict());
        mockMvc.perform(delete("/formations/{id}", 999_999).with(connecte(chef)))
                .andExpect(status().isNotFound());
        ecrire(post("/formations"), "{\"intitule\":\" \"}", status().isBadRequest());

        assertThat(actions()).isEmpty();
    }

    @Test
    void publierModifierCloturerEtSupprimerUneOffreSontTraces() throws Exception {
        long id = id(ecrire(post("/offres"), offre("Stage Java"), status().isCreated()), "$.id");
        ecrire(put("/offres/{id}", id), offre("Emploi Java"), status().isOk());
        ecrire(patch("/offres/{id}", id), "{\"titre\":\"Stage Kotlin\"}", status().isOk());
        mockMvc.perform(patch("/offres/{id}/cloture", id).with(connecte(chef))).andExpect(status().isOk());
        mockMvc.perform(delete("/offres/{id}", id).with(connecte(chef))).andExpect(status().isNoContent());

        assertThat(actions()).containsExactly("OFFRE_PUBLIEE", "OFFRE_MODIFIEE", "OFFRE_MODIFIEE", "OFFRE_CLOTUREE",
                "OFFRE_SUPPRIMEE");
        assertThat(cibles()).containsOnly(id);
        assertThat(details().get(0)).isEqualTo(Map.of("formations", 1, "pdf", false));
    }

    // ------------------------------------------------------------ groupes, événements, liens

    @Test
    void lesGroupesEtLeursMembresSontTraces() throws Exception {
        Utilisateur awa = participant("Awa");
        long id = id(ecrire(post("/groupes"), groupeJson("Full Stack 2026"), status().isCreated()), "$.id");
        ecrire(put("/groupes/{id}", id), groupeJson("Full Stack 2026 bis"), status().isOk());
        ecrire(post("/groupes/{id}/membres", id), "{\"utilisateurId\":" + awa.getId() + ",\"role\":\"MEMBRE\"}",
                status().isCreated());
        ecrire(patch("/groupes/{id}/membres/{u}", id, awa.getId()), "{\"role\":\"MODERATEUR\"}", status().isOk());
        mockMvc.perform(delete("/groupes/{id}/membres/{u}", id, awa.getId()).with(connecte(chef)))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/groupes/{id}", id).with(connecte(chef))).andExpect(status().isNoContent());

        assertThat(actions()).containsExactly("GROUPE_CREE", "GROUPE_MODIFIE", "MEMBRE_AJOUTE", "ROLE_MODIFIE",
                "MEMBRE_RETIRE", "GROUPE_SUPPRIME");
        assertThat(cibles()).containsExactly(id, id, awa.getId(), awa.getId(), awa.getId(), id);
        assertThat(details().get(3)).isEqualTo(Map.of("groupeId", (int) id, "role", "MODERATEUR"));
    }

    @Test
    void creerModifierEtSupprimerUnEvenementSontTraces() throws Exception {
        LocalDateTime debut = LocalDateTime.now().plusDays(3).withNano(0);
        long id = id(ecrire(post("/evenements"), evenement(debut, "ODC Dakar"), status().isCreated()), "$.id");
        ecrire(put("/evenements/{id}", id), evenement(debut, "ODC Ouaga"), status().isOk());
        mockMvc.perform(delete("/evenements/{id}", id).with(connecte(chef))).andExpect(status().isNoContent());

        assertThat(actions()).containsExactly("EVENEMENT_CREE", "EVENEMENT_MODIFIE", "EVENEMENT_SUPPRIME");
        assertThat(cibles()).containsOnly(id);
        assertThat(details().get(2)).isEqualTo(Map.of("inscrits", 0));
    }

    @Test
    void creerEtRevoquerUnLienDInvitationSontTraces() throws Exception {
        Groupe groupe = groupe("Full Stack 2026");
        String reponse = ecrire(post("/invitations/liens"), "{\"groupeId\":" + groupe.getId()
                + ",\"statutFormation\":\"TERMINEE\",\"type\":\"CAMPAGNE\",\"dureeJours\":7,"
                + "\"emailInvite\":\"awa.lien@exemple.com\"}", status().isCreated());
        long id = id(reponse, "$.lien.id");
        String jeton = ((String) JsonPath.read(reponse, "$.url")).replaceAll(".*jeton=", "");
        mockMvc.perform(post("/invitations/liens/{id}/revocation", id).with(connecte(chef)))
                .andExpect(status().is2xxSuccessful());

        assertThat(actions()).containsExactly("LIEN_CREE", "LIEN_REVOQUE");
        assertThat(cibles()).containsOnly(id);
        assertThat(details().get(0)).containsEntry("emailImpose", true).containsEntry("type", "CAMPAGNE");
        assertThat(detailTexte()).doesNotContain("awa.lien@exemple.com").doesNotContain(jeton);
    }

    // ------------------------------------------------------------ modération

    @Test
    void traiterUnSignalementAvecSuppressionDuMessageNeLaisseQuUneTrace() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        Message message = messageDeGroupe(ben, "Message déplacé");
        Signalement signalement = new Signalement(awa, message, null, "Propos déplacés", LocalDateTime.now());
        entityManager.persist(signalement);

        ecrire(patch("/signalements/{id}", signalement.getId()), "{\"supprimerMessage\":true}", status().isOk());

        uneSeuleTrace("SIGNALEMENT_TRAITE", "SIGNALEMENT", signalement.getId(), Map.of("supprimerMessage", true));
        assertThat(detailTexte()).doesNotContain("déplacé");
    }

    @Test
    void supprimerUnMessageEstTrace() throws Exception {
        Message message = messageDeGroupe(participant("Ben"), "Bonjour");

        mockMvc.perform(delete("/messagerie/messages/{id}", message.getId()).with(connecte(chef)))
                .andExpect(status().is2xxSuccessful());

        uneSeuleTrace("MESSAGE_SUPPRIME", "MESSAGE", message.getId(), Map.of());
    }

    @Test
    void accepterEtRefuserUneDemandeDAdhesionSontTraces() throws Exception {
        Groupe groupe = groupe("Full Stack 2026");
        DemandeAdhesion premiere = new DemandeAdhesion(groupe, participant("Awa"), null, LocalDateTime.now());
        DemandeAdhesion seconde = new DemandeAdhesion(groupe, participant("Ben"), "Je veux", LocalDateTime.now());
        entityManager.persist(premiere);
        entityManager.persist(seconde);

        ecrire(patch("/demandes-adhesion/{id}", premiere.getId()), "{\"decision\":\"ACCEPTEE\"}", status().isOk());
        ecrire(patch("/demandes-adhesion/{id}", seconde.getId()),
                "{\"decision\":\"REFUSEE\",\"motif\":\"Promotion complète\"}", status().isOk());

        assertThat(actions()).containsExactly("ADHESION_ACCEPTEE", "ADHESION_REFUSEE");
        assertThat(cibles()).containsExactly(premiere.getId(), seconde.getId());
        assertThat(detailTexte()).doesNotContain("complète").doesNotContain("Je veux");
    }

    @Test
    void lAdminQuiSupprimeLaPublicationOuLeCommentaireDUnAutreEstTrace() throws Exception {
        Groupe groupe = groupe("Full Stack 2026");
        Utilisateur awa = participant("Awa");
        Publication publication = publication(awa, groupe);
        Commentaire commentaire = new Commentaire(publication, awa, null, "Merci", LocalDateTime.now());
        entityManager.persist(commentaire);

        mockMvc.perform(delete("/commentaires/{id}", commentaire.getId()).with(connecte(chef)))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/publications/{id}", publication.getId()).with(connecte(chef)))
                .andExpect(status().isNoContent());

        assertThat(actions()).containsExactly("COMMENTAIRE_SUPPRIME", "PUBLICATION_SUPPRIMEE");
        assertThat(cibles()).containsExactly(commentaire.getId(), publication.getId());
    }

    @Test
    void sansAdministrateurAucuneTraceAuteurOuModerateur() throws Exception {
        Groupe groupe = groupe("Full Stack 2026");
        Utilisateur awa = participant("Awa");
        Utilisateur moderateur = participant("Moussa");
        membreDepot.saveAndFlush(new MembreGroupe(groupe, awa, RoleGroupe.MEMBRE, LocalDateTime.now()));
        membreDepot.saveAndFlush(new MembreGroupe(groupe, moderateur, RoleGroupe.MODERATEUR, LocalDateTime.now()));
        Publication parAwa = publication(awa, groupe);
        Publication autre = publication(awa, groupe);
        Publication duChef = publication(chef, groupe);

        mockMvc.perform(delete("/publications/{id}", parAwa.getId()).with(connecte(awa)))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/publications/{id}", autre.getId()).with(connecte(moderateur)))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/publications/{id}", duChef.getId()).with(connecte(chef)))
                .andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM journal_admin WHERE cible_id IN (?, ?, ?)",
                Long.class, parAwa.getId(), autre.getId(), duChef.getId())).isZero();
    }

    @Test
    void lesCategoriesDePublicationSontTracees() throws Exception {
        long id = id(ecrire(post("/publications/categories"), "{\"libelle\":\"Emplois\"}", status().isCreated()),
                "$.id");
        ecrire(put("/publications/categories/{id}", id), "{\"libelle\":\"Emplois et stages\"}", status().isOk());
        mockMvc.perform(delete("/publications/categories/{id}", id).with(connecte(chef)))
                .andExpect(status().isNoContent());

        assertThat(actions()).containsExactly("CATEGORIE_CREEE", "CATEGORIE_MODIFIEE", "CATEGORIE_SUPPRIMEE");
        assertThat(cibles()).containsOnly(id);
    }

    @Test
    void supprimerUnParcoursClassroomEstTrace() throws Exception {
        Groupe groupe = groupe("Full Stack 2026");
        ecrire(put("/groupes/{id}/classroom", groupe.getId()), "{\"titre\":\"Parcours Full Stack\"}",
                status().is2xxSuccessful());

        mockMvc.perform(delete("/groupes/{id}/classroom", groupe.getId()).with(connecte(chef)))
                .andExpect(status().isNoContent());

        uneSeuleTrace("PARCOURS_SUPPRIME", "GROUPE", groupe.getId(), Map.of("fichiers", 0));
    }

    // ------------------------------------------------------------ lecture

    @Test
    void laLectureFiltreEtTrieLaPlusRecenteDAbord() throws Exception {
        Utilisateur second = admin("Second");
        inserer(chef.getId(), "OFFRE_PUBLIEE", "OFFRE", 1L, LocalDateTime.of(2026, 12, 1, 10, 0));
        inserer(chef.getId(), "OFFRE_CLOTUREE", "OFFRE", 1L, LocalDateTime.of(2026, 12, 20, 10, 0));
        inserer(second.getId(), "GROUPE_CREE", "GROUPE", 2L, LocalDateTime.of(2026, 12, 10, 10, 0));

        mockMvc.perform(get("/admin/journal").param("admin", chef.getId().toString()).with(connecte(second)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].action").value("OFFRE_CLOTUREE"))
                .andExpect(jsonPath("$.content[1].action").value("OFFRE_PUBLIEE"))
                .andExpect(jsonPath("$.content[0].nomAdmin").value("Chef Admin"))
                .andExpect(jsonPath("$.content[0].admin.email").doesNotExist());
        mockMvc.perform(get("/admin/journal").param("typeCible", "GROUPE").param("admin", second.getId().toString())
                .with(connecte(chef)))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].cibleId").value(2));
        mockMvc.perform(get("/admin/journal").param("action", "OFFRE_PUBLIEE").param("admin", chef.getId().toString())
                .with(connecte(chef)))
                .andExpect(jsonPath("$.totalElements").value(1));
        mockMvc.perform(get("/admin/journal").param("du", "2026-12-05").param("au", "2026-12-10")
                .param("admin", second.getId().toString()).with(connecte(chef)))
                .andExpect(jsonPath("$.totalElements").value(1));
        mockMvc.perform(get("/admin/journal").param("du", "2026-12-11").param("au", "2026-12-31")
                .param("admin", second.getId().toString()).with(connecte(chef)))
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void uneTraceResteQuandLeCompteAdminEstSupprime() throws Exception {
        Utilisateur parti = admin("Parti");
        long trace = inserer(parti.getId(), "FORMATION_CREEE", "FORMATION", 5L, LocalDateTime.now());
        synchroniser();
        jdbc.update("DELETE FROM utilisateur WHERE id = ?", parti.getId());

        mockMvc.perform(get("/admin/journal").param("action", "FORMATION_CREEE").with(connecte(chef)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.id == " + trace + ")].nomAdmin").value("Compte supprimé"))
                .andExpect(jsonPath("$.content[?(@.id == " + trace + ")].admin").value(org.hamcrest.Matchers
                        .contains((Object) null)));
    }

    @Test
    void lesTracesDePlusDeDouzeMoisSontEffacees() {
        long ancienne = inserer(chef.getId(), "OFFRE_PUBLIEE", "OFFRE", 1L, LocalDateTime.now().minusMonths(12)
                .minusDays(1));
        long recente = inserer(chef.getId(), "OFFRE_PUBLIEE", "OFFRE", 1L, LocalDateTime.now().minusMonths(11));

        serviceJournal.effacerAnciennes();

        assertThat(jdbc.queryForList("SELECT id FROM journal_admin WHERE id IN (?, ?)", Long.class, ancienne,
                recente)).containsExactly(recente);
    }

    @Test
    void leJournalEstReserveAuxAdministrateurs() throws Exception {
        Utilisateur awa = participant("Awa");
        mockMvc.perform(get("/admin/journal").with(connecte(awa))).andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/journal").with(connecteAvecLeRole(chef, Role.PARTICIPANT)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/journal")).andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/admin/journal").with(connecte(chef))).andExpect(status().is4xxClientError());
    }

    // ------------------------------------------------------------ outils

    private String ecrire(MockHttpServletRequestBuilder requete, String corps, ResultMatcher attendu)
            throws Exception {
        return mockMvc.perform(requete.with(connecte(chef)).contentType(MediaType.APPLICATION_JSON).content(corps))
                .andExpect(attendu).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private static long id(String json, String chemin) {
        return ((Number) JsonPath.read(json, chemin)).longValue();
    }

    private List<Map<String, Object>> traces() {
        return jdbc.queryForList("SELECT action, type_cible, cible_id, detail::text AS detail FROM journal_admin "
                + "WHERE admin_id = ? ORDER BY id", chef.getId());
    }

    private List<String> actions() {
        return traces().stream().map(trace -> (String) trace.get("action")).toList();
    }

    private List<Long> cibles() {
        return traces().stream().map(trace -> (Long) trace.get("cible_id")).toList();
    }

    private List<Map<String, Object>> details() {
        return traces().stream().map(trace -> JsonPath.<Map<String, Object>>read((String) trace.get("detail"), "$"))
                .toList();
    }

    private String detailTexte() {
        return String.join(" ", traces().stream().map(trace -> (String) trace.get("detail")).toList());
    }

    private void uneSeuleTrace(String action, String typeCible, Long cibleId, Map<String, Object> detail) {
        List<Map<String, Object>> traces = traces();
        assertThat(traces).hasSize(1);
        assertThat(traces.get(0).get("action")).isEqualTo(action);
        assertThat(traces.get(0).get("type_cible")).isEqualTo(typeCible);
        assertThat(traces.get(0).get("cible_id")).isEqualTo(cibleId);
        assertThat(details().get(0)).isEqualTo(detail);
    }

    private long inserer(Long adminId, String action, String typeCible, Long cibleId, LocalDateTime date) {
        return jdbc.queryForObject("INSERT INTO journal_admin (admin_id, action, type_cible, cible_id, date_action) "
                + "VALUES (?, ?, ?, ?, ?) RETURNING id", Long.class, adminId, action, typeCible, cibleId, date);
    }

    private Groupe groupe(String intitule) {
        return groupeDepot.saveAndFlush(new Groupe(web, intitule, null, LocalDateTime.now()));
    }

    private String groupeJson(String intitule) {
        return "{\"formationId\":" + web.getId() + ",\"intitule\":\"" + intitule + "\",\"description\":null}";
    }

    private String offre(String titre) {
        return """
                {"titre":"%s","organisation":"Orange","typeContrat":"STAGE","description":"Description",
                 "competencesRequises":"Java","contactCandidature":"rh@exemple.com","formationsIds":[%d]}
                """.formatted(titre, web.getId());
    }

    private static String evenement(LocalDateTime debut, String lieu) {
        return """
                {"titre":"Atelier Angular","type":"ATELIER","debut":"%s","fin":"%s","format":"PRESENTIEL",
                 "lieu":"%s","lienVisio":null,"places":null,"groupeId":null}
                """.formatted(debut, debut.plusHours(2), lieu);
    }

    private Message messageDeGroupe(Utilisateur expediteur, String contenu) {
        formationValidee(expediteur, web);
        Long conversationId = jdbc.queryForObject("SELECT id FROM conversation WHERE formation_id = ?", Long.class,
                web.getId());
        Conversation conversation = conversationDepot.findById(conversationId).orElseThrow();
        Message message = new Message(conversation, expediteur, contenu);
        entityManager.persist(message);
        entityManager.flush();
        return message;
    }

    private Publication publication(Utilisateur auteur, Groupe groupe) {
        Publication publication = new Publication(auteur, groupe, LocalDateTime.now());
        publication.setCategorie(entityManager.createQuery(
                "SELECT c FROM CategoriePublication c WHERE c.libelle = 'Entraide'", CategoriePublication.class)
                .getSingleResult());
        publication.setTexte("Qui connaît Angular ?");
        entityManager.persist(publication);
        entityManager.flush();
        return publication;
    }
}
