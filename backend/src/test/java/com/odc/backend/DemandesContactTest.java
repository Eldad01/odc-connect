package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.odc.backend.depot.DemandeContactDepot;
import com.odc.backend.entite.DemandeContact;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.StatutDemande;
import com.odc.backend.entite.Utilisateur;

/** Demandes de contact : POST, GET et PATCH /messagerie/demandes (PARTICIPANT seulement). */
class DemandesContactTest extends BaseMessagerieTest {

    @Autowired
    private DemandeContactDepot demandeDepot;

    @Test
    void envoieUneDemandeEtNotifieLeDestinataire() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");

        String json = envoyer(awa, ben.getId())
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/messagerie/demandes/"
                        + demandeDepot.findByDemandeurIdAndDestinataireId(awa.getId(), ben.getId()).orElseThrow().getId())))
                .andExpect(jsonPath("$.statut").value("EN_ATTENTE"))
                .andExpect(jsonPath("$.demandeur.id").value(awa.getId()))
                .andExpect(jsonPath("$.destinataire.prenom").value("Ben"))
                .andReturn().getResponse().getContentAsString();

        assertThat(json).doesNotContain("@exemple.com");
        assertThat(notifications(ben, "DEMANDE_CONTACT", awa)).isEqualTo(1);
    }

    @Test
    void refuseUneDemandeASoiMeme() throws Exception {
        Utilisateur awa = participant("Awa");

        envoyer(awa, awa.getId()).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void refuseUneDemandeSansDestinataire() throws Exception {
        mockMvc.perform(post("/messagerie/demandes").with(connecte(participant("Awa")))
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void pasDeDemandeDansLaMemeFormationValidee() throws Exception {
        Formation java = formation("Java");
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        Utilisateur kadi = participant("Kadi");
        formationValidee(awa, java);
        formationValidee(ben, java);
        formationEnAttente(kadi, java);

        envoyer(awa, ben.getId()).andExpect(status().isBadRequest());
        // une période encore en attente ne compte pas : la demande est possible
        envoyer(awa, kadi.getId()).andExpect(status().isCreated());
    }

    @Test
    void pasDeDemandeAUnAdministrateur() throws Exception {
        envoyer(participant("Awa"), admin("Chef").getId()).andExpect(status().isBadRequest());
    }

    @Test
    void destinataireInconnuOuInactifDonne404() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur suspendu = utilisateur("Sam", "Suspendu", Role.PARTICIPANT, StatutCompte.SUSPENDU_INACTIF);

        envoyer(awa, 999999L).andExpect(status().isNotFound());
        envoyer(awa, suspendu.getId()).andExpect(status().isNotFound());
    }

    @Test
    void uneDemandeEnAttenteOuAccepteeDansUnSensOuLAutreDonne409() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        Utilisateur kadi = participant("Kadi");
        demande(awa, ben, StatutDemande.EN_ATTENTE);
        demande(kadi, awa, StatutDemande.ACCEPTEE);

        envoyer(awa, ben.getId()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(409));
        envoyer(ben, awa.getId()).andExpect(status().isConflict());
        envoyer(awa, kadi.getId()).andExpect(status().isConflict());
    }

    @Test
    void uneDemandeRefuseePeutEtreRenvoyee() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        DemandeContact refusee = demande(awa, ben, StatutDemande.REFUSEE);

        envoyer(awa, ben.getId())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(refusee.getId()))
                .andExpect(jsonPath("$.statut").value("EN_ATTENTE"))
                .andExpect(jsonPath("$.dateReponse").doesNotExist());
        assertThat(notifications(ben, "DEMANDE_CONTACT", awa)).isEqualTo(1);
    }

    @Test
    void listeLesDemandesRecuesEtEnvoyeesEnAttenteDAbord() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        Utilisateur kadi = participant("Kadi");
        Utilisateur rose = participant("Rose");
        demande(ben, awa, StatutDemande.REFUSEE);
        demande(kadi, awa, StatutDemande.EN_ATTENTE);
        demande(awa, rose, StatutDemande.EN_ATTENTE);

        mockMvc.perform(get("/messagerie/demandes").param("sens", "recues").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].demandeur.id").value(kadi.getId()))
                .andExpect(jsonPath("$.content[0].statut").value("EN_ATTENTE"))
                .andExpect(jsonPath("$.content[1].statut").value("REFUSEE"));
        mockMvc.perform(get("/messagerie/demandes").param("sens", "envoyees").with(connecte(awa)))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].destinataire.id").value(rose.getId()));
        mockMvc.perform(get("/messagerie/demandes").param("sens", "autre").with(connecte(awa)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void leDestinataireAccepteEtLeDemandeurEstNotifie() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        DemandeContact demande = demande(awa, ben, StatutDemande.EN_ATTENTE);

        repondre(ben, demande, "ACCEPTEE")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("ACCEPTEE"))
                .andExpect(jsonPath("$.dateReponse").exists());

        assertThat(notifications(awa, "DEMANDE_ACCEPTEE", ben)).isEqualTo(1);
        mockMvc.perform(get("/membres/{id}", ben.getId()).with(connecte(awa)))
                .andExpect(jsonPath("$.relation").value("CONTACT"));
    }

    @Test
    void leDestinataireRefuseSansNotification() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        DemandeContact demande = demande(awa, ben, StatutDemande.EN_ATTENTE);

        repondre(ben, demande, "REFUSEE").andExpect(status().isOk()).andExpect(jsonPath("$.statut").value("REFUSEE"));

        assertThat(notifications(awa, "DEMANDE_ACCEPTEE", ben)).isZero();
    }

    @Test
    void seulLeDestinatairePeutRepondre() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        Utilisateur kadi = participant("Kadi");
        DemandeContact demande = demande(awa, ben, StatutDemande.EN_ATTENTE);

        repondre(awa, demande, "ACCEPTEE").andExpect(status().isForbidden());
        repondre(kadi, demande, "ACCEPTEE").andExpect(status().isNotFound());
        mockMvc.perform(patch("/messagerie/demandes/{id}", 999999).with(connecte(ben))
                .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"ACCEPTEE\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void uneDemandeDejaRepondueDonne409EtUneDecisionInvalide400() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        DemandeContact refusee = demande(awa, ben, StatutDemande.REFUSEE);
        DemandeContact enAttente = demande(participant("Kadi"), ben, StatutDemande.EN_ATTENTE);

        repondre(ben, refusee, "ACCEPTEE").andExpect(status().isConflict());
        repondre(ben, enAttente, "EN_ATTENTE").andExpect(status().isBadRequest());
        repondre(ben, enAttente, "PEUT_ETRE").andExpect(status().isBadRequest());
    }

    @Test
    void unAdministrateurNEnvoiePasDeDemande() throws Exception {
        Utilisateur chef = admin("Chef");
        Utilisateur awa = participant("Awa");
        DemandeContact demande = demande(participant("Ben"), awa, StatutDemande.EN_ATTENTE);

        envoyer(chef, awa.getId()).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(403));
        mockMvc.perform(get("/messagerie/demandes").with(connecte(chef))).andExpect(status().isForbidden());
        repondre(chef, demande, "ACCEPTEE").andExpect(status().isForbidden());
    }

    @Test
    void sansJetonRetourne401() throws Exception {
        mockMvc.perform(get("/messagerie/demandes")).andExpect(status().isUnauthorized());
    }

    private ResultActions envoyer(Utilisateur demandeur, Long destinataireId) throws Exception {
        return mockMvc.perform(post("/messagerie/demandes").with(connecte(demandeur))
                .contentType(MediaType.APPLICATION_JSON).content("{\"destinataireId\":" + destinataireId + "}"));
    }

    private ResultActions repondre(Utilisateur utilisateur, DemandeContact demande, String decision) throws Exception {
        return mockMvc.perform(patch("/messagerie/demandes/{id}", demande.getId()).with(connecte(utilisateur))
                .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"" + decision + "\"}"));
    }

    private DemandeContact demande(Utilisateur demandeur, Utilisateur destinataire, StatutDemande statut) {
        DemandeContact demande = new DemandeContact(demandeur, destinataire, LocalDateTime.now());
        if (statut != StatutDemande.EN_ATTENTE) {
            demande.repondre(statut, LocalDateTime.now());
        }
        return demandeDepot.save(demande);
    }

    private int notifications(Utilisateur destinataire, String type, Utilisateur lie) {
        entityManager.flush();
        return jdbc.queryForObject(
                "SELECT count(*) FROM notification WHERE participant_id = ? AND type = ? AND utilisateur_lie_id = ?",
                Integer.class, destinataire.getId(), type, lie.getId());
    }
}
