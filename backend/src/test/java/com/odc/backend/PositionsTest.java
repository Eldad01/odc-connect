package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.odc.backend.depot.ConversationDepot;
import com.odc.backend.entite.Conversation;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.planificateur.TachePartagesPosition;

/** Partage de position : /positions/moi, /positions/moi/coordonnees et GET /positions. */
class PositionsTest extends BaseMessagerieTest {

    @Autowired
    private ConversationDepot conversationDepot;
    @Autowired
    private TachePartagesPosition tache;

    @Test
    void parDefautLeModeFantome() throws Exception {
        mockMvc.perform(get("/positions/moi").with(connecte(participant("Awa"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.actif").value(false))
                .andExpect(jsonPath("$.latitude").doesNotExist());
    }

    /** Lot 12 : la durée est encore acceptée mais ignorée ; le partage reste actif jusqu'à l'arrêt. */
    @Test
    void laDureeEstIgnoreeEtLePartageResteActif() throws Exception {
        Utilisateur awa = participant("Awa");

        regler(awa, "{\"visibilite\":\"CONTACTS\",\"duree\":\"UNE_HEURE\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.actif").value(true))
                .andExpect(jsonPath("$.visibilite").value("CONTACTS"))
                .andExpect(jsonPath("$.dateFin").doesNotExist());
        regler(awa, "{\"visibilite\":\"CONTACTS\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dateFin").doesNotExist());
        mockMvc.perform(get("/positions/moi").with(connecte(awa))).andExpect(jsonPath("$.actif").value(true));
    }

    /** Lot 12 : la position étant arrondie, TOUS n'exige plus de confirmation (confirmeTous ignoré). */
    @Test
    void tousNExigePlusDeConfirmation() throws Exception {
        Utilisateur awa = participant("Awa");

        regler(awa, "{\"visibilite\":\"TOUS\",\"duree\":\"HUIT_HEURES\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.visibilite").value("TOUS"));
        regler(awa, "{\"visibilite\":\"TOUS\",\"confirmeTous\":false}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.visibilite").value("TOUS"));
    }

    @Test
    void lesDestinatairesSeulementPourChoisis() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        Utilisateur invite = utilisateur("Paul", "Invite", Role.PARTICIPANT, StatutCompte.INVITATION_ENVOYEE);

        regler(awa, "{\"visibilite\":\"CHOISIS\",\"duree\":\"UNE_HEURE\"}").andExpect(status().isBadRequest());
        regler(awa, "{\"visibilite\":\"CHOISIS\",\"duree\":\"UNE_HEURE\",\"destinataires\":[]}")
                .andExpect(status().isBadRequest());
        regler(awa, "{\"visibilite\":\"CONTACTS\",\"duree\":\"UNE_HEURE\",\"destinataires\":[" + ben.getId() + "]}")
                .andExpect(status().isBadRequest());
        regler(awa, "{\"visibilite\":\"CHOISIS\",\"duree\":\"UNE_HEURE\",\"destinataires\":[" + awa.getId() + "]}")
                .andExpect(status().isBadRequest());
        regler(awa, "{\"visibilite\":\"CHOISIS\",\"duree\":\"UNE_HEURE\",\"destinataires\":[" + invite.getId() + "]}")
                .andExpect(status().isNotFound());
        regler(awa, "{\"visibilite\":\"CHOISIS\",\"duree\":\"UNE_HEURE\",\"destinataires\":[" + ben.getId() + "]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.destinataires.length()").value(1))
                .andExpect(jsonPath("$.destinataires[0].id").value(ben.getId()));
        mockMvc.perform(put("/positions/moi").with(connecte(awa)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"duree\":\"UNE_HEURE\"}")).andExpect(status().isBadRequest());
    }

    @Test
    void lesCoordonneesExigentUnPartageActif() throws Exception {
        Utilisateur awa = participant("Awa");

        placer(awa, 12.37, -1.52).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(409));
        regler(awa, "{\"visibilite\":\"CONTACTS\",\"duree\":\"UNE_HEURE\"}");
        // Lot 12 : arrondie au niveau VILLE (0,1°) ; la précision envoyée n'est pas gardée.
        placer(awa, 12.37, -1.52)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.latitude").value(12.4))
                .andExpect(jsonPath("$.longitude").value(-1.5))
                .andExpect(jsonPath("$.niveau").value("VILLE"))
                .andExpect(jsonPath("$.precisionMetres").doesNotExist())
                .andExpect(jsonPath("$.datePosition").exists());
        placer(awa, 91, 0).andExpect(status().isBadRequest());
        placer(awa, 0, -181).andExpect(status().isBadRequest());
    }

    @Test
    void arreterEffaceLaPosition() throws Exception {
        Utilisateur awa = participant("Awa");
        regler(awa, "{\"visibilite\":\"CONTACTS\",\"duree\":\"ILLIMITEE\"}");
        placer(awa, 12.37, -1.52);

        mockMvc.perform(delete("/positions/moi").with(connecte(awa))).andExpect(status().isNoContent());

        assertThat(lignesDePartage(awa)).isZero();
        mockMvc.perform(get("/positions/moi").with(connecte(awa))).andExpect(jsonPath("$.actif").value(false));
        placer(awa, 12.37, -1.52).andExpect(status().isConflict());
        mockMvc.perform(delete("/positions/moi").with(connecte(awa))).andExpect(status().isNoContent());
    }

    @Test
    void chacunNeVoitQueLesPositionsAutorisees() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        Utilisateur kadi = participant("Kadi");
        Utilisateur rose = participant("Rose");
        Utilisateur chef = admin("Chef");
        conversationDepot.save(Conversation.privee(awa, ben));
        // Awa : ses contacts (Ben) ; Kadi : Rose seulement ; Rose : tout le monde
        partager(awa, "{\"visibilite\":\"CONTACTS\",\"duree\":\"UNE_HEURE\"}");
        partager(kadi, "{\"visibilite\":\"CHOISIS\",\"duree\":\"UNE_HEURE\",\"destinataires\":[" + rose.getId() + "]}");
        partager(rose, "{\"visibilite\":\"TOUS\",\"duree\":\"UNE_HEURE\",\"confirmeTous\":true}");

        visibles(ben).andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].id").value(awa.getId()))
                .andExpect(jsonPath("$.content[0].latitude").value(12.4))
                .andExpect(jsonPath("$.content[0].niveau").value("VILLE"))
                .andExpect(jsonPath("$.content[0].depuis.unite").value("MINUTES"))
                .andExpect(jsonPath("$.content[0].datePosition").doesNotExist())
                .andExpect(jsonPath("$.content[0].precisionMetres").doesNotExist())
                .andExpect(jsonPath("$.content[1].id").value(rose.getId()));
        visibles(rose).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(kadi.getId()));
        // l'ADMIN n'a aucun droit particulier
        visibles(chef).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(rose.getId()));
        // sa propre position n'est pas dans la liste
        String json = visibles(awa).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(rose.getId()))
                .andReturn().getResponse().getContentAsString();
        assertThat(json).doesNotContain("@exemple.com");
    }

    @Test
    void unPartageSansPositionOuExpireNEstPasVisible() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur rose = participant("Rose");
        Utilisateur jean = participant("Jean");
        regler(rose, "{\"visibilite\":\"TOUS\",\"duree\":\"UNE_HEURE\",\"confirmeTous\":true}");
        partager(jean, "{\"visibilite\":\"TOUS\",\"duree\":\"UNE_HEURE\",\"confirmeTous\":true}");
        expirer(jean);

        visibles(awa).andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(get("/positions/moi").with(connecte(jean))).andExpect(jsonPath("$.actif").value(false));
        placer(jean, 1, 1).andExpect(status().isConflict());
    }

    @Test
    void laTachePlanifieeSupprimeSeulementLesPartagesExpires() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur jean = participant("Jean");
        Utilisateur rose = participant("Rose");
        partager(awa, "{\"visibilite\":\"CONTACTS\",\"duree\":\"UNE_HEURE\"}");
        partager(jean, "{\"visibilite\":\"CHOISIS\",\"duree\":\"UNE_HEURE\",\"destinataires\":[" + rose.getId() + "]}");
        expirer(jean);

        tache.supprimerPartagesExpires();

        assertThat(lignesDePartage(jean)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM partage_position_destinataire WHERE utilisateur_id = ?",
                Integer.class, jean.getId())).isZero();
        assertThat(lignesDePartage(awa)).isEqualTo(1);
    }

    @Test
    void unPartageExpireEstRemisAZeroQuandOnLeReactive() throws Exception {
        Utilisateur jean = participant("Jean");
        partager(jean, "{\"visibilite\":\"CONTACTS\",\"duree\":\"UNE_HEURE\"}");
        expirer(jean);

        regler(jean, "{\"visibilite\":\"CONTACTS\",\"duree\":\"UNE_HEURE\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.latitude").doesNotExist());
    }

    @Test
    void sansJetonOuCompteSuspendu() throws Exception {
        Utilisateur suspendu = utilisateur("Sam", "Suspendu", Role.PARTICIPANT, StatutCompte.SUSPENDU_INACTIF);

        mockMvc.perform(get("/positions")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/positions/moi").with(connecte(suspendu))).andExpect(status().isForbidden());
        regler(suspendu, "{\"visibilite\":\"CONTACTS\",\"duree\":\"UNE_HEURE\"}").andExpect(status().isForbidden());
    }

    private ResultActions regler(Utilisateur moi, String corps) throws Exception {
        return mockMvc.perform(put("/positions/moi").with(connecte(moi))
                .contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    private ResultActions placer(Utilisateur moi, double latitude, double longitude) throws Exception {
        return mockMvc.perform(post("/positions/moi/coordonnees").with(connecte(moi))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"latitude\":" + latitude + ",\"longitude\":" + longitude + ",\"precisionMetres\":15}"));
    }

    /** Active le partage et donne une position. */
    private void partager(Utilisateur moi, String corps) throws Exception {
        regler(moi, corps).andExpect(status().isOk());
        placer(moi, 12.37, -1.52).andExpect(status().isOk());
    }

    private ResultActions visibles(Utilisateur moi) throws Exception {
        return mockMvc.perform(get("/positions").with(connecte(moi))).andExpect(status().isOk());
    }

    /** Fait comme si le partage avait pris fin il y a une heure. */
    private void expirer(Utilisateur utilisateur) {
        entityManager.flush();
        jdbc.update("UPDATE partage_position SET date_debut = ?, date_fin = ? WHERE utilisateur_id = ?",
                LocalDateTime.now().minusHours(3), LocalDateTime.now().minusHours(1), utilisateur.getId());
        entityManager.clear();
    }

    private int lignesDePartage(Utilisateur utilisateur) {
        entityManager.flush();
        return jdbc.queryForObject("SELECT count(*) FROM partage_position WHERE utilisateur_id = ?", Integer.class,
                utilisateur.getId());
    }
}
