package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.ResultActions;

import com.odc.backend.depot.CategoriePublicationDepot;
import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.MembreGroupeDepot;
import com.odc.backend.entite.CategoriePublication;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.MembreGroupe;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.RoleGroupe;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.service.CommentaireAjoute;
import com.odc.backend.service.MentionAjoutee;

/**
 * Fil de la communauté, étape B (V12) : commentaires (un niveau de réponses,
 * suppression, j'aime), sondages (vote unique, résultats cachés avant de voter,
 * sondage en cours), mentions et suppression en cascade.
 */
@RecordApplicationEvents
class CommentairesSondagesMentionsTest extends BaseMessagerieTest {

    @Autowired
    private CategoriePublicationDepot categorieDepot;
    @Autowired
    private GroupeDepot groupeDepot;
    @Autowired
    private MembreGroupeDepot membreDepot;
    @Autowired
    private ApplicationEvents evenementsPublies;

    // ------------------------------------------------------------ outils

    private Long entraide() {
        return categorieDepot.findAllByOrderByOrdreAscIdAsc().stream()
                .filter(c -> c.getLibelle().equals("Entraide")).map(CategoriePublication::getId).findFirst()
                .orElseThrow();
    }

    private Groupe groupe(String intitule) {
        return groupeDepot.saveAndFlush(new Groupe(formation("Formation " + intitule), intitule, null,
                LocalDateTime.now()));
    }

    private void membre(Groupe groupe, Utilisateur utilisateur, RoleGroupe role) {
        membreDepot.saveAndFlush(new MembreGroupe(groupe, utilisateur, role, LocalDateTime.now()));
    }

    private ResultActions publier(Utilisateur qui, Long groupeId, String extra) throws Exception {
        return mockMvc.perform(post("/publications").with(connecte(qui)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"categorieId\":" + entraide() + ",\"groupeId\":" + groupeId
                        + ",\"texte\":\"Bonjour\"" + (extra.isEmpty() ? "" : "," + extra) + "}"));
    }

    private static String sondage(String options, int duree) {
        return "\"sondage\":{\"question\":\"Quel atelier ?\",\"options\":[" + options + "],\"dureeJours\":" + duree
                + "}";
    }

    private ResultActions commenter(Utilisateur qui, Long publicationId, String texte, Long parentId)
            throws Exception {
        return mockMvc.perform(post("/publications/{id}/commentaires", publicationId).with(connecte(qui))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"texte\":\"" + texte + "\",\"parentId\":" + parentId + "}"));
    }

    private static Long id(ResultActions resultat) throws Exception {
        String reponse = resultat.andReturn().getResponse().getContentAsString();
        return Long.valueOf(reponse.replaceAll("^\\{\"id\":(\\d+).*$", "$1"));
    }

    private Long optionId(Long publicationId, Utilisateur qui, int rang) throws Exception {
        String json = mockMvc.perform(get("/publications/{id}", publicationId).with(connecte(qui)))
                .andReturn().getResponse().getContentAsString();
        List<Object> ids = com.jayway.jsonpath.JsonPath.read(json, "$.sondage.options[*].id");
        return ((Number) ids.get(rang)).longValue();
    }

    private ResultActions voter(Utilisateur qui, Long publicationId, Long optionId) throws Exception {
        return mockMvc.perform(put("/publications/{id}/sondage/vote", publicationId).with(connecte(qui))
                .contentType(MediaType.APPLICATION_JSON).content("{\"optionId\":" + optionId + "}"));
    }

    // -------------------------------------------------------- commentaires

    @Test
    void lesReponsesSontRangeesSousLeCommentairePrincipal() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur administrateur = admin("Admin");
        Long publication = id(publier(administrateur, null, ""));
        Long principal = id(commenter(awa, publication, "Premier", null).andExpect(status().isCreated()));
        Long[] reponses = new Long[4];
        for (int i = 0; i < 4; i++) {
            reponses[i] = id(commenter(administrateur, publication, "Réponse " + i, principal));
        }
        // Réponse à une réponse : rangée sous le commentaire principal
        commenter(awa, publication, "Réponse à une réponse", reponses[0])
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.parentId").value(principal));
        Long second = id(commenter(awa, publication, "Second", null));

        mockMvc.perform(get("/publications/{id}/commentaires", publication).with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].id").value(second))
                .andExpect(jsonPath("$.content[1].id").value(principal))
                .andExpect(jsonPath("$.content[1].nombreReponses").value(5))
                .andExpect(jsonPath("$.content[1].reponses.length()").value(3))
                .andExpect(jsonPath("$.content[1].reponses[0].texte").value("Réponse à une réponse"))
                .andExpect(jsonPath("$.content[1].auteur.email").doesNotExist());
        mockMvc.perform(get("/commentaires/{id}/reponses", principal).param("size", "2").with(connecte(awa)))
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.content.length()").value(2));
        mockMvc.perform(get("/publications/{id}", publication).with(connecte(awa)))
                .andExpect(jsonPath("$.nombreCommentaires").value(7));
        assertThat(evenementsPublies.stream(CommentaireAjoute.class)).hasSize(7);
    }

    @Test
    void unCommentaireTropLongOuSurUnePublicationInvisibleEstRefuse() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur administrateur = admin("Admin");
        Long publication = id(publier(administrateur, null, ""));
        Long invisible = id(publier(administrateur, groupe("Data CO").getId(), ""));

        commenter(awa, publication, "a".repeat(2001), null).andExpect(status().isBadRequest());
        commenter(awa, invisible, "Bonjour", null).andExpect(status().isNotFound());
        mockMvc.perform(get("/publications/{id}/commentaires", invisible).with(connecte(awa)))
                .andExpect(status().isNotFound());
    }

    @Test
    void unCommentaireAvecReponsesGardeSaPlaceEtNeCompteplus() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur moussa = participant("Moussa");
        Long publication = id(publier(admin("Admin"), null, ""));
        Long principal = id(commenter(awa, publication, "À supprimer", null));
        Long reponse = id(commenter(moussa, publication, "Une réponse", principal));

        mockMvc.perform(delete("/commentaires/{id}", principal).with(connecte(awa)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/publications/{id}/commentaires", publication).with(connecte(moussa)))
                .andExpect(jsonPath("$.content[0].supprime").value(true))
                .andExpect(jsonPath("$.content[0].texte").value((Object) null))
                .andExpect(jsonPath("$.content[0].reponses[0].texte").value("Une réponse"));
        mockMvc.perform(get("/publications/{id}", publication).with(connecte(moussa)))
                .andExpect(jsonPath("$.nombreCommentaires").value(1));
        commenter(moussa, publication, "Encore", principal).andExpect(status().isConflict());
        mockMvc.perform(put("/commentaires/{id}/reaction", principal).with(connecte(moussa)))
                .andExpect(status().isNotFound());

        // La dernière réponse supprimée : le commentaire gardé disparaît aussi
        mockMvc.perform(delete("/commentaires/{id}", reponse).with(connecte(moussa)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/publications/{id}/commentaires", publication).with(connecte(moussa)))
                .andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(get("/publications/{id}", publication).with(connecte(moussa)))
                .andExpect(jsonPath("$.nombreCommentaires").value(0));
    }

    @Test
    void lesDroitsDeSuppressionDesCommentairesSuiventLeRoleDansLeGroupe() throws Exception {
        Groupe groupe = groupe("Full Stack CO");
        Utilisateur awa = participant("Awa");
        Utilisateur simple = participant("Simple");
        Utilisateur intervenant = participant("Intervenant");
        Utilisateur moderateur = participant("Moderateur");
        Utilisateur formateur = participant("Formateur");
        membre(groupe, awa, RoleGroupe.MEMBRE);
        membre(groupe, simple, RoleGroupe.MEMBRE);
        membre(groupe, intervenant, RoleGroupe.INTERVENANT);
        membre(groupe, moderateur, RoleGroupe.MODERATEUR);
        membre(groupe, formateur, RoleGroupe.FORMATEUR);
        Long publication = id(publier(awa, groupe.getId(), ""));
        Long c1 = id(commenter(awa, publication, "1", null));

        mockMvc.perform(delete("/commentaires/{id}", c1).with(connecte(simple))).andExpect(status().isForbidden());
        mockMvc.perform(delete("/commentaires/{id}", c1).with(connecte(intervenant)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/publications/{id}/commentaires", publication).with(connecte(moderateur)))
                .andExpect(jsonPath("$.content[0].peutSupprimer").value(true));
        mockMvc.perform(delete("/commentaires/{id}", c1).with(connecte(moderateur)))
                .andExpect(status().isNoContent());
        Long c2 = id(commenter(awa, publication, "2", null));
        mockMvc.perform(delete("/commentaires/{id}", c2).with(connecte(formateur))).andExpect(status().isNoContent());
        Long c3 = id(commenter(awa, publication, "3", null));
        mockMvc.perform(delete("/commentaires/{id}", c3).with(connecte(admin("Admin"))))
                .andExpect(status().isNoContent());
    }

    @Test
    void jaimeSurUnCommentaireSansDoublon() throws Exception {
        Utilisateur awa = participant("Awa");
        Long publication = id(publier(admin("Admin"), null, ""));
        Long commentaire = id(commenter(awa, publication, "À aimer", null));

        mockMvc.perform(put("/commentaires/{id}/reaction", commentaire).with(connecte(awa)))
                .andExpect(jsonPath("$.nombreJaime").value(1));
        mockMvc.perform(put("/commentaires/{id}/reaction", commentaire).with(connecte(awa)))
                .andExpect(jsonPath("$.nombreJaime").value(1));
        mockMvc.perform(get("/publications/{id}/commentaires", publication).with(connecte(awa)))
                .andExpect(jsonPath("$.content[0].jaime").value(true));
        mockMvc.perform(delete("/commentaires/{id}/reaction", commentaire).with(connecte(awa)))
                .andExpect(jsonPath("$.nombreJaime").value(0));
    }

    // ------------------------------------------------------------- sondages

    @Test
    void lesSondagesSontControlesALaCreation() throws Exception {
        Utilisateur administrateur = admin("Admin");

        publier(administrateur, null, sondage("\"A\"", 7)).andExpect(status().isBadRequest());
        publier(administrateur, null, sondage("\"A\",\"B\",\"C\",\"D\",\"E\",\"F\"", 7))
                .andExpect(status().isBadRequest());
        publier(administrateur, null, sondage("\"A\",\"B\"", 5))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("La durée du sondage doit être de 3, 7 ou 14 jours."));
        publier(administrateur, null, sondage("\"Java\",\"java \"", 7)).andExpect(status().isBadRequest());
        publier(administrateur, null, sondage("\"A\",\"B\"", 7) + ",\"lien\":\"https://exemple.com\"")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Une publication a une seule pièce jointe : une image, un lien, un sondage, une vidéo ou un fichier."));
        Long id = id(publier(administrateur, null, sondage("\"Angular\",\"Spring\",\"Docker\"", 7))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sondage.question").value("Quel atelier ?"))
                .andExpect(jsonPath("$.sondage.options.length()").value(3))
                .andExpect(jsonPath("$.sondage.ouvert").value(true)));
        // Un lien ne peut pas s'ajouter à une publication qui a un sondage
        mockMvc.perform(put("/publications/{id}", id).with(connecte(administrateur))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"categorieId\":" + entraide() + ",\"texte\":\"x\",\"lien\":\"https://exemple.com\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unVoteParMembreModifiableEtResultatsCachesAvantDeVoter() throws Exception {
        Utilisateur administrateur = admin("Admin");
        Utilisateur awa = participant("Awa");
        Utilisateur moussa = participant("Moussa");
        Long publication = id(publier(administrateur, null, sondage("\"Angular\",\"Spring\",\"Docker\"", 7)));
        Long angular = optionId(publication, awa, 0);
        Long spring = optionId(publication, awa, 1);

        voter(moussa, publication, angular).andExpect(status().isOk());
        mockMvc.perform(get("/publications/{id}", publication).with(connecte(awa)))
                .andExpect(jsonPath("$.sondage.nombreVotes").value(1))
                .andExpect(jsonPath("$.sondage.resultatsVisibles").value(false))
                .andExpect(jsonPath("$.sondage.options[0].votes").value((Object) null))
                .andExpect(jsonPath("$.sondage.monVote").value((Object) null));
        voter(awa, publication, spring)
                .andExpect(jsonPath("$.monVote").value(spring))
                .andExpect(jsonPath("$.resultatsVisibles").value(true))
                .andExpect(jsonPath("$.nombreVotes").value(2))
                .andExpect(jsonPath("$.options[1].votes").value(1))
                .andExpect(jsonPath("$.options[1].pourcentage").value(50));
        // Changement de vote : toujours un seul vote
        voter(awa, publication, angular)
                .andExpect(jsonPath("$.nombreVotes").value(2))
                .andExpect(jsonPath("$.options[0].votes").value(2))
                .andExpect(jsonPath("$.options[0].pourcentage").value(100))
                .andExpect(jsonPath("$.options[1].pourcentage").value(0));
        // L'auteur voit les résultats sans voter
        mockMvc.perform(get("/publications/{id}", publication).with(connecte(administrateur)))
                .andExpect(jsonPath("$.sondage.resultatsVisibles").value(true));

        Long autre = id(publier(administrateur, null, sondage("\"X\",\"Y\"", 3)));
        voter(awa, publication, optionId(autre, awa, 0)).andExpect(status().isBadRequest());
        Long sansSondage = id(publier(administrateur, null, ""));
        voter(awa, sansSondage, angular).andExpect(status().isNotFound());
    }

    @Test
    void unSondageFermeRefuseLesVotesEtMontreLesResultats() throws Exception {
        Utilisateur awa = participant("Awa");
        Long publication = id(publier(admin("Admin"), null, sondage("\"A\",\"B\"", 3)));
        Long option = optionId(publication, awa, 0);
        jdbc.update("UPDATE sondage SET date_fin = ? WHERE publication_id = ?", LocalDateTime.now().minusMinutes(1),
                publication);
        synchroniser();

        voter(awa, publication, option)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Le sondage est fermé."));
        mockMvc.perform(get("/publications/{id}", publication).with(connecte(awa)))
                .andExpect(jsonPath("$.sondage.ouvert").value(false))
                .andExpect(jsonPath("$.sondage.resultatsVisibles").value(true));
    }

    @Test
    void leSondageEnCoursEstLePlusRecentVisible() throws Exception {
        Utilisateur administrateur = admin("Admin");
        Utilisateur awa = participant("Awa");
        Groupe sien = groupe("Full Stack CO");
        Groupe autre = groupe("Data CO");
        membre(sien, awa, RoleGroupe.MEMBRE);

        mockMvc.perform(get("/publications/sondage-en-cours").with(connecte(awa)))
                .andExpect(status().isNoContent());
        Long ancien = id(publier(administrateur, sien.getId(), sondage("\"A\",\"B\"", 7)));
        id(publier(administrateur, autre.getId(), sondage("\"C\",\"D\"", 7)));
        mockMvc.perform(get("/publications/sondage-en-cours").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(ancien))
                .andExpect(jsonPath("$.sondage.question").value("Quel atelier ?"));
        mockMvc.perform(get("/publications/sondage-en-cours").param("groupe", autre.getId().toString())
                .with(connecte(awa)))
                .andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------- mentions

    @Test
    void lesMentionsAcceptentLesMembresDuGroupeEtLesAdmins() throws Exception {
        Groupe groupe = groupe("Full Stack CO");
        Utilisateur awa = participant("Awa");
        Utilisateur moussa = participant("Moussa");
        Utilisateur exterieur = participant("Exterieur");
        Utilisateur administrateur = admin("Admin");
        Utilisateur suspendu = utilisateur("Rose", "Suspendue", Role.PARTICIPANT, StatutCompte.SUSPENDU_INACTIF);
        membre(groupe, awa, RoleGroupe.MEMBRE);
        membre(groupe, moussa, RoleGroupe.MEMBRE);
        membre(groupe, suspendu, RoleGroupe.MEMBRE);

        publier(awa, groupe.getId(), "\"mentions\":[" + exterieur.getId() + "]").andExpect(status().isBadRequest());
        publier(awa, groupe.getId(), "\"mentions\":[" + suspendu.getId() + "]").andExpect(status().isBadRequest());
        Long publication = id(publier(awa, groupe.getId(), "\"mentions\":[" + moussa.getId() + ","
                + moussa.getId() + "," + awa.getId() + "," + administrateur.getId() + "]")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.mentions.length()").value(2))
                .andExpect(jsonPath("$.mentions[?(@.id == " + moussa.getId() + ")].prenom").value("Moussa"))
                .andExpect(jsonPath("$.mentions[0].email").doesNotExist()));
        assertThat(evenementsPublies.stream(MentionAjoutee.class)).hasSize(2);

        // Modification : seules les nouvelles mentions produisent un événement
        mockMvc.perform(put("/publications/{id}", publication).with(connecte(awa))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"categorieId\":" + entraide() + ",\"texte\":\"Bonjour\",\"mentions\":[" + moussa.getId()
                        + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mentions.length()").value(1));
        assertThat(evenementsPublies.stream(MentionAjoutee.class)).hasSize(2);

        // Dans un commentaire
        mockMvc.perform(post("/publications/{id}/commentaires", publication).with(connecte(moussa))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"texte\":\"Merci\",\"mentions\":[" + awa.getId() + "]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.mentions[0].id").value(awa.getId()));
        mockMvc.perform(post("/publications/{id}/commentaires", publication).with(connecte(moussa))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"texte\":\"Psst\",\"mentions\":[" + exterieur.getId() + "]}"))
                .andExpect(status().isBadRequest());
        assertThat(evenementsPublies.stream(MentionAjoutee.class)).hasSize(3);
    }

    // ------------------------------------------------------------- cascade

    @Test
    void supprimerUnePublicationNeLaisseRienEnBase() throws Exception {
        Utilisateur administrateur = admin("Admin");
        Utilisateur awa = participant("Awa");
        Long publication = id(publier(administrateur, null, sondage("\"A\",\"B\"", 7) + ",\"mentions\":["
                + awa.getId() + "]"));
        voter(awa, publication, optionId(publication, awa, 0));
        Long commentaire = id(mockMvc.perform(post("/publications/{id}/commentaires", publication)
                .with(connecte(awa)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"texte\":\"Super\",\"mentions\":[" + administrateur.getId() + "]}")));
        commenter(administrateur, publication, "Merci", commentaire);
        mockMvc.perform(put("/commentaires/{id}/reaction", commentaire).with(connecte(administrateur)));
        mockMvc.perform(put("/publications/{id}/reaction", publication).with(connecte(awa)));
        mockMvc.perform(put("/publications/{id}/enregistrement", publication).with(connecte(awa)));

        mockMvc.perform(delete("/publications/{id}", publication).with(connecte(administrateur)))
                .andExpect(status().isNoContent());
        synchroniser();

        for (String table : List.of("publication", "commentaire", "reaction_commentaire", "sondage",
                "option_sondage", "vote_sondage", "mention_publication", "mention_commentaire",
                "reaction_publication", "publication_enregistree")) {
            assertThat(jdbc.queryForObject("SELECT count(*) FROM " + table, Long.class)).as(table).isZero();
        }
    }
}
