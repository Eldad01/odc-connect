package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.odc.backend.depot.ConversationDepot;
import com.odc.backend.depot.DemandeContactDepot;
import com.odc.backend.depot.MessageDepot;
import com.odc.backend.entite.Conversation;
import com.odc.backend.entite.DemandeContact;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Message;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.StatutDemande;
import com.odc.backend.entite.Utilisateur;

/** Conversations, messages, lecture, confirmations de lecture et modération (/messagerie). */
@AncienComportement // lot 13 : groupes de messagerie et e-mails d'offres activés
class MessagerieTest extends BaseMessagerieTest {

    private static final String DEMANDE = "Envoyez d'abord une demande de contact.";

    @Autowired
    private DemandeContactDepot demandeDepot;
    @Autowired
    private ConversationDepot conversationDepot;
    @Autowired
    private MessageDepot messageDepot;

    // ---------- Conversations privées ----------

    @Test
    void ouvreUneConversationPriveeDansLaMemeFormationPuisLaRetrouve() throws Exception {
        Formation java = formation("Java");
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        formationValidee(awa, java);
        formationValidee(ben, java);

        long id = id(ouvrir(ben, awa).andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("PRIVEE"))
                .andExpect(jsonPath("$.titre").value("Awa Participant"))
                .andExpect(jsonPath("$.autre.id").value(awa.getId())));
        ouvrir(awa, ben).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));

        Long plusPetit = Math.min(awa.getId(), ben.getId());
        assertThat(jdbc.queryForObject("SELECT utilisateur_a_id FROM conversation WHERE id = ?", Long.class, id))
                .isEqualTo(plusPetit);
    }

    @Test
    void unAdministrateurEtUnParticipantSEcriventSansDemande() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur chef = admin("Chef");
        Utilisateur ben = participant("Ben");

        ouvrir(awa, chef).andExpect(status().isCreated());
        ouvrir(chef, ben).andExpect(status().isCreated());
    }

    @Test
    void sansRelationIlFautUneDemandeAcceptee() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        Utilisateur kadi = participant("Kadi");
        Utilisateur rose = participant("Rose");
        demande(awa, kadi, StatutDemande.EN_ATTENTE);
        demande(rose, awa, StatutDemande.ACCEPTEE);

        ouvrir(awa, ben).andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value(DEMANDE));
        ouvrir(awa, kadi).andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value(DEMANDE));
        ouvrir(awa, rose).andExpect(status().isCreated());
    }

    @Test
    void conversationAvecSoiMemeOuUnMembreInconnu() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur invite = utilisateur("Paul", "Invite", Role.PARTICIPANT, StatutCompte.INVITATION_ENVOYEE);

        ouvrir(awa, awa).andExpect(status().isBadRequest());
        ouvrir(awa, invite).andExpect(status().isNotFound());
        mockMvc.perform(post("/messagerie/conversations/privees").with(connecte(awa))
                .contentType(MediaType.APPLICATION_JSON).content("{\"utilisateurId\":999999}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void sansJetonRetourne401() throws Exception {
        mockMvc.perform(get("/messagerie/conversations")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/messagerie/non-lus")).andExpect(status().isUnauthorized());
    }

    // ---------- Liste des conversations et groupes ----------

    @Test
    void listeLesConversationsPriveesEtLesGroupesLePlusRecentDAbord() throws Exception {
        Formation java = formation("Java QW");
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        Utilisateur chef = admin("Chef");
        formationValidee(awa, java);
        formationValidee(ben, java);
        activite(ben, LocalDateTime.now().minusSeconds(20));

        long privee = id(ouvrir(awa, ben));
        long avecChef = id(ouvrir(chef, awa));
        envoyer(ben, privee, "Salut Awa");
        long groupe = groupe(awa, java);
        envoyer(chef, avecChef, "Bonjour de l'équipe");
        envoyer(ben, groupe, "Bienvenue au groupe");
        long membres = 2 + adminsActifs();

        mockMvc.perform(get("/messagerie/conversations").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[0].id").value(groupe))
                .andExpect(jsonPath("$.content[0].type").value("GROUPE"))
                .andExpect(jsonPath("$.content[0].titre").value("Java QW"))
                .andExpect(jsonPath("$.content[0].formationId").value(java.getId()))
                .andExpect(jsonPath("$.content[0].nombreMembres").value(membres))
                .andExpect(jsonPath("$.content[0].extrait").value("Bienvenue au groupe"))
                .andExpect(jsonPath("$.content[0].nonLus").value(1))
                .andExpect(jsonPath("$.content[1].id").value(avecChef))
                .andExpect(jsonPath("$.content[2].id").value(privee))
                .andExpect(jsonPath("$.content[2].titre").value("Ben Participant"))
                .andExpect(jsonPath("$.content[2].enLigne").value(true))
                .andExpect(jsonPath("$.content[2].extrait").value("Salut Awa"))
                .andExpect(jsonPath("$.content[2].dateDernierMessage").exists());
        mockMvc.perform(get("/messagerie/non-lus").with(connecte(awa)))
                .andExpect(jsonPath("$.nombre").value(3));
    }

    @Test
    void unGroupeNEstVisibleQueParSesMembres() throws Exception {
        Formation java = formation("Java");
        Utilisateur awa = participant("Awa");
        Utilisateur kadi = participant("Kadi");
        formationValidee(awa, java);
        formationEnAttente(kadi, java);
        long groupe = groupe(awa, java);

        mockMvc.perform(get("/messagerie/conversations").with(connecte(kadi)))
                .andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(get("/messagerie/conversations/{id}/messages", groupe).with(connecte(kadi)))
                .andExpect(status().isNotFound());
        envoyerSansVerifier(kadi, groupe, "Bonjour").andExpect(status().isNotFound());
        // un ADMIN est membre de tous les groupes
        mockMvc.perform(get("/messagerie/conversations/{id}/messages", groupe).with(connecte(admin("Chef"))))
                .andExpect(status().isOk());
    }

    @Test
    void uneConversationPriveeDAutresPersonnesDonne404() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur chef = admin("Chef");
        long privee = id(ouvrir(awa, chef));
        Utilisateur intrus = admin("Intrus");

        mockMvc.perform(get("/messagerie/conversations/{id}/messages", privee).with(connecte(intrus)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/messagerie/conversations/{id}/messages", 999999).with(connecte(awa)))
                .andExpect(status().isNotFound());
    }

    @Test
    void lExtraitDuDernierMessageEstCourt() throws Exception {
        Utilisateur awa = participant("Awa");
        long privee = id(ouvrir(awa, admin("Chef")));
        envoyer(awa, privee, "x".repeat(300));

        String extrait = JsonPath.read(mockMvc.perform(get("/messagerie/conversations").with(connecte(awa)))
                .andReturn().getResponse().getContentAsString(), "$.content[0].extrait");
        assertThat(extrait).hasSizeLessThanOrEqualTo(100).endsWith("…");
    }

    // ---------- Messages ----------

    @Test
    void lesTrenteDerniersPuisLHistoriquePuisLesNouveaux() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur chef = admin("Chef");
        long privee = id(ouvrir(awa, chef));
        Conversation conversation = conversationDepot.findById(privee).orElseThrow();
        long[] ids = new long[35];
        for (int i = 0; i < 35; i++) {
            ids[i] = messageDepot.save(new Message(conversation, i % 2 == 0 ? awa : chef, "Message " + i)).getId();
        }

        mockMvc.perform(get("/messagerie/conversations/{id}/messages", privee).with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(30))
                .andExpect(jsonPath("$[0].contenu").value("Message 5"))
                .andExpect(jsonPath("$[29].contenu").value("Message 34"));
        mockMvc.perform(get("/messagerie/conversations/{id}/messages", privee).param("avant", String.valueOf(ids[5]))
                .with(connecte(awa)))
                .andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$[0].contenu").value("Message 0"))
                .andExpect(jsonPath("$[4].contenu").value("Message 4"));
        mockMvc.perform(get("/messagerie/conversations/{id}/messages", privee).param("apres", String.valueOf(ids[32]))
                .with(connecte(awa)))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].contenu").value("Message 33"))
                .andExpect(jsonPath("$[0].moi").value(false))
                .andExpect(jsonPath("$[1].moi").value(true));
        mockMvc.perform(get("/messagerie/conversations/{id}/messages", privee).param("avant", "1").param("apres", "1")
                .with(connecte(awa)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void leContenuFaitDe1A2000CaracteresApresSuppressionDesEspaces() throws Exception {
        Utilisateur awa = participant("Awa");
        long privee = id(ouvrir(awa, admin("Chef")));

        envoyerSansVerifier(awa, privee, "  Bonjour  ").andExpect(status().isCreated())
                .andExpect(jsonPath("$.contenu").value("Bonjour"))
                .andExpect(jsonPath("$.expediteur.id").value(awa.getId()))
                .andExpect(jsonPath("$.moi").value(true));
        envoyerSansVerifier(awa, privee, "   ").andExpect(status().isBadRequest());
        envoyerSansVerifier(awa, privee, " " + "a".repeat(2000) + " ").andExpect(status().isCreated());
        envoyerSansVerifier(awa, privee, "a".repeat(2001)).andExpect(status().isBadRequest());
        mockMvc.perform(post("/messagerie/conversations/{id}/messages", privee).with(connecte(awa))
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void ecrireSansLeDroitDonne403MemeSiLaConversationExiste() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        // conversation restée d'une ancienne relation (par exemple une formation qui n'est plus validée)
        long privee = conversationDepot.save(Conversation.privee(awa, ben)).getId();

        envoyerSansVerifier(awa, privee, "Bonjour").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(DEMANDE));
    }

    @Test
    void uneSeuleNotificationNonLueParConversationPrivee() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur chef = admin("Chef");
        long privee = id(ouvrir(awa, chef));

        envoyer(awa, privee, "Un");
        envoyer(awa, privee, "Deux");
        long trois = envoyer(awa, privee, "Trois");
        assertThat(notificationsMessage(chef, privee, false)).isEqualTo(1);

        lire(chef, privee, trois).andExpect(status().isOk());
        assertThat(notificationsMessage(chef, privee, false)).isZero();

        envoyer(awa, privee, "Quatre");
        assertThat(notificationsMessage(chef, privee, false)).isEqualTo(1);
        assertThat(notificationsMessage(chef, privee, true)).isEqualTo(1);
        assertThat(notificationsMessage(awa, privee, false)).isZero();
    }

    @Test
    void pasDeNotificationPourUnGroupe() throws Exception {
        Formation java = formation("Java");
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        formationValidee(awa, java);
        formationValidee(ben, java);
        long groupe = groupe(awa, java);

        envoyer(awa, groupe, "Bonjour à tous");

        assertThat(notificationsMessage(ben, groupe, false)).isZero();
    }

    @Test
    void lesNonLusBaissentApresLectureEtLaLectureNeReculePas() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur chef = admin("Chef");
        long privee = id(ouvrir(awa, chef));
        envoyer(awa, privee, "Ma question"); // ses propres messages ne comptent jamais
        long un = envoyer(chef, privee, "Un");
        envoyer(chef, privee, "Deux");
        long trois = envoyer(chef, privee, "Trois");

        mockMvc.perform(get("/messagerie/non-lus").with(connecte(awa))).andExpect(jsonPath("$.nombre").value(3));
        lire(awa, privee, trois).andExpect(jsonPath("$.dernierMessageLuId").value(trois));
        lire(awa, privee, un).andExpect(jsonPath("$.dernierMessageLuId").value(trois));
        mockMvc.perform(get("/messagerie/non-lus").with(connecte(awa))).andExpect(jsonPath("$.nombre").value(0));
    }

    @Test
    void repondreVautLectureDeCeQuiPrecede() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur chef = admin("Chef");
        long privee = id(ouvrir(awa, chef));
        envoyer(chef, privee, "Question");

        envoyer(awa, privee, "Réponse");

        mockMvc.perform(get("/messagerie/non-lus").with(connecte(awa))).andExpect(jsonPath("$.nombre").value(0));
    }

    @Test
    void lireUnMessageDUneAutreConversationDonne404() throws Exception {
        Utilisateur awa = participant("Awa");
        long avecChef = id(ouvrir(awa, admin("Chef")));
        long avecAutre = id(ouvrir(awa, admin("Autre")));
        long ailleurs = envoyer(awa, avecAutre, "Ailleurs");

        lire(awa, avecChef, ailleurs).andExpect(status().isNotFound());
        lire(participant("Ben"), avecAutre, ailleurs).andExpect(status().isNotFound());
    }

    // ---------- Confirmations de lecture ----------

    @Test
    void conversationPriveeEnvoyePuisLu() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur chef = admin("Chef");
        long privee = id(ouvrir(awa, chef));
        long message = envoyer(awa, privee, "Bonjour");

        derniersMessages(awa, privee).andExpect(jsonPath("$[0].statutLecture").value("ENVOYE"));
        // le destinataire ne voit pas de confirmation sur les messages des autres
        derniersMessages(chef, privee).andExpect(jsonPath("$[0].statutLecture").value(nullValue()));

        lire(chef, privee, message);
        derniersMessages(awa, privee).andExpect(jsonPath("$[0].statutLecture").value("LU"));
    }

    @Test
    void confirmationsReciproquesEnConversationPrivee() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur chef = admin("Chef");
        long privee = id(ouvrir(awa, chef));
        long deAwa = envoyer(awa, privee, "Bonjour");
        long deChef = envoyer(chef, privee, "Bonjour Awa");
        lire(chef, privee, deChef);
        lire(awa, privee, deChef);

        parametres(chef, false).andExpect(status().isOk());
        // Chef a désactivé ses confirmations : Awa ne le voit jamais comme ayant lu…
        derniersMessages(awa, privee).andExpect(jsonPath("$[0].id").value(deAwa))
                .andExpect(jsonPath("$[0].statutLecture").value("ENVOYE"));
        // … et Chef ne voit plus aucune confirmation.
        derniersMessages(chef, privee).andExpect(jsonPath("$[1].statutLecture").value(nullValue()));
    }

    @Test
    void groupeLuParEtTotalDesMembres() throws Exception {
        Formation java = formation("Java");
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        Utilisateur kadi = participant("Kadi");
        formationValidee(awa, java);
        formationValidee(ben, java);
        formationValidee(kadi, java);
        long groupe = groupe(awa, java);
        long message = envoyer(awa, groupe, "Bonjour le groupe");
        long total = 2 + adminsActifs();

        lire(ben, groupe, message);
        parametres(kadi, false);
        lire(kadi, groupe, message);

        derniersMessages(awa, groupe)
                .andExpect(jsonPath("$[0].luPar").value(1))
                .andExpect(jsonPath("$[0].totalMembres").value(total))
                .andExpect(jsonPath("$[0].statutLecture").value(nullValue()));
        derniersMessages(ben, groupe).andExpect(jsonPath("$[0].luPar").value(nullValue()));
    }

    @Test
    void reglagesDeLaMessagerie() throws Exception {
        Utilisateur awa = participant("Awa");

        mockMvc.perform(get("/messagerie/parametres").with(connecte(awa)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.confirmationLecture").value(true));
        parametres(awa, false).andExpect(jsonPath("$.confirmationLecture").value(false));
        mockMvc.perform(get("/messagerie/parametres").with(connecte(awa)))
                .andExpect(jsonPath("$.confirmationLecture").value(false));
        mockMvc.perform(patch("/messagerie/parametres").with(connecte(awa))
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    // ---------- Modération ----------

    @Test
    void lAdministrateurEpingleUnMessageDeGroupe() throws Exception {
        Formation java = formation("Java");
        Utilisateur awa = participant("Awa");
        formationValidee(awa, java);
        Utilisateur chef = admin("Chef");
        long groupe = groupe(awa, java);
        long message = envoyer(awa, groupe, "Règlement du groupe");

        epingler(chef, message, true).andExpect(status().isOk()).andExpect(jsonPath("$.epingle").value(true));
        mockMvc.perform(get("/messagerie/conversations/{id}/epingles", groupe).with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(message));
        epingler(chef, message, false).andExpect(jsonPath("$.epingle").value(false));
        mockMvc.perform(get("/messagerie/conversations/{id}/epingles", groupe).with(connecte(awa)))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void onNEpinglePasUnMessagePriveEtUnParticipantNePeutPasEpingler() throws Exception {
        Formation java = formation("Java");
        Utilisateur awa = participant("Awa");
        formationValidee(awa, java);
        Utilisateur chef = admin("Chef");
        long privee = id(ouvrir(awa, chef));
        long prive = envoyer(awa, privee, "Privé");
        long groupe = groupe(awa, java);
        long deGroupe = envoyer(awa, groupe, "Groupe");

        epingler(chef, prive, true).andExpect(status().isBadRequest());
        epingler(awa, deGroupe, true).andExpect(status().isForbidden());
        // jeton ADMIN pour un compte qui est en réalité participant : refusé aussi
        mockMvc.perform(patch("/messagerie/messages/{id}/epingle", deGroupe).with(connecteAvecLeRole(awa, Role.ADMIN))
                .contentType(MediaType.APPLICATION_JSON).content("{\"epingle\":true}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void lAdministrateurSupprimeUnMessageSansQueSonContenuSoitRenvoye() throws Exception {
        Formation java = formation("Java");
        Utilisateur awa = participant("Awa");
        formationValidee(awa, java);
        Utilisateur chef = admin("Chef");
        long groupe = groupe(awa, java);
        long message = envoyer(awa, groupe, "Contenu à modérer");

        mockMvc.perform(delete("/messagerie/messages/{id}", message).with(connecte(chef)))
                .andExpect(status().isNoContent());

        String json = derniersMessages(awa, groupe)
                .andExpect(jsonPath("$[0].supprime").value(true))
                .andExpect(jsonPath("$[0].contenu").value("Ce message a été supprimé"))
                .andReturn().getResponse().getContentAsString();
        assertThat(json).doesNotContain("Contenu à modérer");
        entityManager.flush();
        assertThat(jdbc.queryForObject("SELECT supprime_par_id FROM message WHERE id = ?", Long.class, message))
                .isEqualTo(chef.getId());
        epingler(chef, message, true).andExpect(status().isConflict());
    }

    @Test
    void seulUnAdministrateurQuiYAAccesSupprime() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur chef = admin("Chef");
        long privee = id(ouvrir(awa, chef));
        long message = envoyer(awa, privee, "Entre nous");

        mockMvc.perform(delete("/messagerie/messages/{id}", message).with(connecte(awa)))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/messagerie/messages/{id}", message).with(connecte(admin("Autre"))))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/messagerie/messages/{id}", 999999).with(connecte(chef)))
                .andExpect(status().isNotFound());
    }

    // ---------- Outils ----------

    private ResultActions ouvrir(Utilisateur moi, Utilisateur autre) throws Exception {
        return mockMvc.perform(post("/messagerie/conversations/privees").with(connecte(moi))
                .contentType(MediaType.APPLICATION_JSON).content("{\"utilisateurId\":" + autre.getId() + "}"));
    }

    private ResultActions envoyerSansVerifier(Utilisateur moi, long conversationId, String contenu) throws Exception {
        return mockMvc.perform(post("/messagerie/conversations/{id}/messages", conversationId).with(connecte(moi))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"contenu\":\"" + contenu + "\"}"));
    }

    /** Envoie un message et renvoie son identifiant. */
    private long envoyer(Utilisateur moi, long conversationId, String contenu) throws Exception {
        return id(envoyerSansVerifier(moi, conversationId, contenu).andExpect(status().isCreated()));
    }

    private ResultActions lire(Utilisateur moi, long conversationId, long messageId) throws Exception {
        return mockMvc.perform(post("/messagerie/conversations/{id}/lecture", conversationId).with(connecte(moi))
                .contentType(MediaType.APPLICATION_JSON).content("{\"dernierMessageId\":" + messageId + "}"));
    }

    private ResultActions derniersMessages(Utilisateur moi, long conversationId) throws Exception {
        return mockMvc.perform(get("/messagerie/conversations/{id}/messages", conversationId).with(connecte(moi)))
                .andExpect(status().isOk());
    }

    private ResultActions parametres(Utilisateur moi, boolean confirmation) throws Exception {
        return mockMvc.perform(patch("/messagerie/parametres").with(connecte(moi))
                .contentType(MediaType.APPLICATION_JSON).content("{\"confirmationLecture\":" + confirmation + "}"));
    }

    private ResultActions epingler(Utilisateur moi, long messageId, boolean epingle) throws Exception {
        return mockMvc.perform(patch("/messagerie/messages/{id}/epingle", messageId).with(connecte(moi))
                .contentType(MediaType.APPLICATION_JSON).content("{\"epingle\":" + epingle + "}"));
    }

    /** Identifiant du groupe de cette formation, créé en listant les conversations d'un membre. */
    private long groupe(Utilisateur membre, Formation formation) throws Exception {
        mockMvc.perform(get("/messagerie/conversations").with(connecte(membre))).andExpect(status().isOk());
        return jdbc.queryForObject("SELECT id FROM conversation WHERE formation_id = ?", Long.class,
                formation.getId());
    }

    private long id(ResultActions resultat) throws Exception {
        Number id = JsonPath.read(resultat.andReturn().getResponse().getContentAsString(), "$.id");
        return id.longValue();
    }

    private long adminsActifs() {
        entityManager.flush();
        return jdbc.queryForObject("SELECT count(*) FROM utilisateur WHERE role = 'ADMIN' AND statut = 'ACTIF'",
                Long.class);
    }

    private int notificationsMessage(Utilisateur destinataire, long conversationId, boolean lue) {
        entityManager.flush();
        return jdbc.queryForObject("SELECT count(*) FROM notification WHERE participant_id = ? AND conversation_id = ?"
                + " AND type = 'NOUVEAU_MESSAGE' AND lue = ?", Integer.class, destinataire.getId(), conversationId, lue);
    }

    private void demande(Utilisateur demandeur, Utilisateur destinataire, StatutDemande statut) {
        DemandeContact demande = new DemandeContact(demandeur, destinataire, LocalDateTime.now());
        if (statut != StatutDemande.EN_ATTENTE) {
            demande.repondre(statut, LocalDateTime.now());
        }
        demandeDepot.save(demande);
    }

    private void activite(Utilisateur utilisateur, LocalDateTime moment) {
        entityManager.flush();
        jdbc.update("UPDATE utilisateur SET derniere_activite = ? WHERE id = ?", moment, utilisateur.getId());
        entityManager.clear();
    }
}
