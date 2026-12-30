package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.odc.backend.depot.DemandeContactDepot;
import com.odc.backend.entite.DemandeContact;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.StatutDemande;
import com.odc.backend.entite.Utilisateur;

/** Annuaire GET /membres et profil public GET /membres/{id}. */
class MembresTest extends BaseMessagerieTest {

    @Autowired
    private DemandeContactDepot demandeDepot;

    @Test
    void listeLesMembresActifsParDebutDuNomOuDuPrenomSansEmail() throws Exception {
        Utilisateur awa = participant("Awa");
        utilisateur("Kadi", "Qwerty", Role.PARTICIPANT, StatutCompte.ACTIF);
        utilisateur("Bakary", "QWANZA", Role.PARTICIPANT, StatutCompte.ACTIF);
        utilisateur("Qwami", "Diallo", Role.ADMIN, StatutCompte.ACTIF);
        utilisateur("Paul", "Qwinvite", Role.PARTICIPANT, StatutCompte.INVITATION_ENVOYEE);
        utilisateur("Rose", "Qwsuspendu", Role.PARTICIPANT, StatutCompte.SUSPENDU_INACTIF);

        String json = mockMvc.perform(get("/membres").param("nom", "qW").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[0].nom").value("Diallo"))
                .andExpect(jsonPath("$.content[0].role").value("ADMIN"))
                .andExpect(jsonPath("$.content[1].nom").value("QWANZA"))
                .andExpect(jsonPath("$.content[2].nom").value("Qwerty"))
                .andExpect(jsonPath("$.content[2].prenom").value("Kadi"))
                .andExpect(jsonPath("$.content[2].enLigne").value(false))
                .andExpect(jsonPath("$.content[2].email").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        assertThat(json).doesNotContain("@exemple.com");
    }

    @Test
    void unNomAvecJokerEstChercheTelQuel() throws Exception {
        Utilisateur awa = participant("Awa");
        utilisateur("Kadi", "Qwerty", Role.PARTICIPANT, StatutCompte.ACTIF);

        mockMvc.perform(get("/membres").param("nom", "%").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void filtreParFormationValideeEtAfficheLesFormationsValidees() throws Exception {
        Utilisateur awa = participant("Awa");
        Formation java = formation("Java avancé QW");
        Formation web = formation("Web QW");
        Utilisateur valide = utilisateur("Kadi", "Qwerty", Role.PARTICIPANT, StatutCompte.ACTIF);
        Utilisateur enAttente = utilisateur("Bakary", "Qwanza", Role.PARTICIPANT, StatutCompte.ACTIF);
        formationValidee(valide, java);
        formationValidee(valide, web);
        formationEnAttente(enAttente, java);

        mockMvc.perform(get("/membres").param("formation", java.getId().toString()).with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(valide.getId()))
                .andExpect(jsonPath("$.content[0].formationsValidees.length()").value(2))
                .andExpect(jsonPath("$.content[0].formationsValidees[0].intitule").value("Java avancé QW"))
                .andExpect(jsonPath("$.content[0].formationsValidees[1].intitule").value("Web QW"));
        mockMvc.perform(get("/membres").param("nom", "qwanza").with(connecte(awa)))
                .andExpect(jsonPath("$.content[0].formationsValidees.length()").value(0));
    }

    @Test
    void filtreLesMembresEnLigneEtParRole() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur enLigne = utilisateur("Kadi", "Qwerty", Role.PARTICIPANT, StatutCompte.ACTIF);
        Utilisateur horsLigne = utilisateur("Bakary", "Qwanza", Role.PARTICIPANT, StatutCompte.ACTIF);
        Utilisateur adminEnLigne = utilisateur("Qwami", "Diallo", Role.ADMIN, StatutCompte.ACTIF);
        utilisateur("Jean", "Qwjamais", Role.PARTICIPANT, StatutCompte.ACTIF);
        activite(enLigne, LocalDateTime.now().minusSeconds(30));
        activite(horsLigne, LocalDateTime.now().minusMinutes(5));
        activite(adminEnLigne, LocalDateTime.now().minusSeconds(10));

        mockMvc.perform(get("/membres").param("nom", "qw").param("enLigne", "true").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].id").value(adminEnLigne.getId()))
                .andExpect(jsonPath("$.content[0].enLigne").value(true))
                .andExpect(jsonPath("$.content[1].id").value(enLigne.getId()));
        mockMvc.perform(get("/membres").param("nom", "qw").param("role", "ADMIN").with(connecte(awa)))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(adminEnLigne.getId()));
        mockMvc.perform(get("/membres").param("nom", "qwanza").with(connecte(awa)))
                .andExpect(jsonPath("$.content[0].enLigne").value(false))
                .andExpect(jsonPath("$.content[0].inactifDepuis.valeur").value(5))
                .andExpect(jsonPath("$.content[0].inactifDepuis.unite").value("MINUTES"))
                .andExpect(jsonPath("$.content[0].derniereActivite").doesNotExist());
    }

    @Test
    void lAnnuaireDonneUneDureeDInactiviteJamaisLaDateExacte() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur absent = utilisateur("Kadi", "Qwabsent", Role.PARTICIPANT, StatutCompte.ACTIF);
        Utilisateur jamais = utilisateur("Jean", "Qwjamais", Role.PARTICIPANT, StatutCompte.ACTIF);
        Utilisateur enLigne = utilisateur("Rose", "Qwenligne", Role.PARTICIPANT, StatutCompte.ACTIF);
        activite(absent, LocalDateTime.now().minusHours(3).minusMinutes(10));
        activite(enLigne, LocalDateTime.now().minusSeconds(20));

        String liste = mockMvc.perform(get("/membres").param("nom", "qw").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.nom == 'Qwabsent')].inactifDepuis.valeur").value(3))
                .andExpect(jsonPath("$.content[?(@.nom == 'Qwabsent')].inactifDepuis.unite").value("HEURES"))
                .andExpect(jsonPath("$.content[?(@.nom == 'Qwjamais')].inactifDepuis").value((Object) null))
                .andExpect(jsonPath("$.content[?(@.nom == 'Qwenligne')].inactifDepuis").value((Object) null))
                .andExpect(jsonPath("$.content[?(@.nom == 'Qwenligne')].enLigne").value(true))
                .andReturn().getResponse().getContentAsString();
        String profil = mockMvc.perform(get("/membres/{id}", absent.getId()).with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inactifDepuis.valeur").value(3))
                .andExpect(jsonPath("$.inactifDepuis.unite").value("HEURES"))
                .andReturn().getResponse().getContentAsString();
        assertThat(liste).doesNotContain("derniereActivite");
        assertThat(profil).doesNotContain("derniereActivite");
    }

    @Test
    void laListeEstPagineeACentAuPlus() throws Exception {
        Utilisateur awa = participant("Awa");
        utilisateur("Kadi", "Qwerty", Role.PARTICIPANT, StatutCompte.ACTIF);
        utilisateur("Bakary", "Qwanza", Role.PARTICIPANT, StatutCompte.ACTIF);

        mockMvc.perform(get("/membres").param("nom", "qw").param("size", "1").with(connecte(awa)))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content.length()").value(1));
        mockMvc.perform(get("/membres").param("size", "500").with(connecte(awa)))
                .andExpect(jsonPath("$.size").value(100));
    }

    @Test
    void unRoleInconnuDonne400() throws Exception {
        mockMvc.perform(get("/membres").param("role", "CHEF").with(connecte(participant("Awa"))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void profilAvecMembreDepuisEtRelationMoi() throws Exception {
        Utilisateur awa = participant("Awa");

        String json = mockMvc.perform(get("/membres/{id}", awa.getId()).with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.prenom").value("Awa"))
                .andExpect(jsonPath("$.membreDepuis").exists())
                .andExpect(jsonPath("$.relation").value("MOI"))
                .andReturn().getResponse().getContentAsString();
        assertThat(json).doesNotContain("@exemple.com");
    }

    @Test
    void relationAdminDansLesDeuxSens() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur chef = admin("Chef");

        relation(awa, chef, "ADMIN");
        relation(chef, awa, "ADMIN");
    }

    @Test
    void relationMemeFormationSeulementAvecUnePeriodeValidee() throws Exception {
        Formation java = formation("Java QW");
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        Utilisateur kadi = participant("Kadi");
        formationValidee(awa, java);
        formationValidee(ben, java);
        formationEnAttente(kadi, java);

        relation(awa, ben, "MEME_FORMATION");
        relation(awa, kadi, "AUCUNE");
    }

    @Test
    void relationsSelonLesDemandesDeContact() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        Utilisateur kadi = participant("Kadi");
        Utilisateur rose = participant("Rose");
        Utilisateur jean = participant("Jean");
        demande(awa, ben, StatutDemande.ACCEPTEE);
        demande(awa, kadi, StatutDemande.EN_ATTENTE);
        demande(rose, awa, StatutDemande.EN_ATTENTE);
        demande(awa, jean, StatutDemande.REFUSEE);

        relation(awa, ben, "CONTACT");
        relation(ben, awa, "CONTACT");
        relation(awa, kadi, "DEMANDE_ENVOYEE");
        relation(kadi, awa, "DEMANDE_RECUE");
        relation(awa, rose, "DEMANDE_RECUE");
        relation(awa, jean, "AUCUNE");
    }

    @Test
    void unMembreInactifOuInconnuDonne404() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur invite = utilisateur("Paul", "Invite", Role.PARTICIPANT, StatutCompte.INVITATION_ENVOYEE);

        mockMvc.perform(get("/membres/{id}", invite.getId()).with(connecte(awa)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404));
        mockMvc.perform(get("/membres/{id}", 999999).with(connecte(awa)))
                .andExpect(status().isNotFound());
    }

    @Test
    void sansJetonRetourne401EtCompteSuspenduRetourne403() throws Exception {
        Utilisateur suspendu = utilisateur("Sam", "Suspendu", Role.PARTICIPANT, StatutCompte.SUSPENDU_INACTIF);

        mockMvc.perform(get("/membres")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/membres").with(connecte(suspendu))).andExpect(status().isForbidden());
        mockMvc.perform(get("/membres/{id}", suspendu.getId()).with(connecte(suspendu)))
                .andExpect(status().isForbidden());
    }

    private void relation(Utilisateur moi, Utilisateur autre, String attendue) throws Exception {
        mockMvc.perform(get("/membres/{id}", autre.getId()).with(connecte(moi)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.relation").value(attendue));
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
        // Le cache JPA du test garde l'ancienne valeur : on le vide pour relire la base.
        entityManager.clear();
    }
}
