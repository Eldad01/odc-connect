package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.MembreGroupeDepot;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.MembreGroupe;
import com.odc.backend.entite.MembreGroupeId;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.RoleGroupe;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;

/**
 * Groupes (promotions) et rôles dans un groupe (V7), avec PostgreSQL et la vraie
 * chaîne de sécurité : droits, erreurs 400, 401, 403, 404 et 409, vie privée.
 */
class GroupesTest extends BaseMessagerieTest {

    @Autowired
    private GroupeDepot groupeDepot;
    @Autowired
    private MembreGroupeDepot membreDepot;

    // ------------------------------------------------------------ données

    private Groupe groupe(Formation formation, String intitule) {
        return groupeDepot.saveAndFlush(new Groupe(formation, intitule, "Promotion de test", LocalDateTime.now()));
    }

    private void membre(Groupe groupe, Utilisateur utilisateur, RoleGroupe role) {
        membreDepot.saveAndFlush(new MembreGroupe(groupe, utilisateur, role, LocalDateTime.now()));
    }

    private void enLigne(Utilisateur utilisateur) {
        utilisateur.setDerniereActivite(LocalDateTime.now());
        utilisateurDepot.saveAndFlush(utilisateur);
    }

    private static String json(Long formationId, String intitule, String description) {
        return "{\"formationId\":" + formationId + ",\"intitule\":\"" + intitule + "\",\"description\":"
                + (description == null ? "null" : "\"" + description + "\"") + "}";
    }

    // ------------------------------------------------------------ lecture

    @Test
    void unParticipantNeVoitQueSesGroupesAvecLesCompteursEtSonRole() throws Exception {
        Formation web = formation("Développement web GR");
        Groupe fullStack = groupe(web, "Full Stack 2026 GR");
        Groupe autre = groupe(web, "Full Stack 2025 GR");
        Utilisateur awa = participant("Awa");
        Utilisateur moussa = participant("Moussa");
        Utilisateur formateur = admin("Issa");
        membre(fullStack, awa, RoleGroupe.MODERATEUR);
        membre(fullStack, moussa, RoleGroupe.MEMBRE);
        membre(fullStack, formateur, RoleGroupe.FORMATEUR);
        membre(autre, moussa, RoleGroupe.MEMBRE);
        enLigne(moussa);

        String reponse = mockMvc.perform(get("/groupes").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].intitule").value("Full Stack 2026 GR"))
                .andExpect(jsonPath("$.content[0].formation.intitule").value("Développement web GR"))
                .andExpect(jsonPath("$.content[0].nombreMembres").value(3))
                // Moussa, et Awa elle-même : sa requête la rend « en ligne »
                .andExpect(jsonPath("$.content[0].nombreEnLigne").value(2))
                .andExpect(jsonPath("$.content[0].monRole").value("MODERATEUR"))
                .andReturn().getResponse().getContentAsString();
        assertThat(reponse).doesNotContain("@exemple.com").doesNotContain("derniereActivite");
    }

    @Test
    void lAdministrateurVoitTousLesGroupesSansEnEtreMembre() throws Exception {
        Formation web = formation("Développement web GR");
        groupe(web, "B Groupe GR");
        groupe(web, "A Groupe GR");
        Utilisateur administrateur = admin("Admin");

        mockMvc.perform(get("/groupes").with(connecte(administrateur)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.intitule == 'A Groupe GR')].nombreMembres").value(0))
                .andExpect(jsonPath("$.content[?(@.intitule == 'A Groupe GR')].monRole").value((Object) null));
    }

    @Test
    void detailAvecEncadrementSansEmailNiDerniereActivite() throws Exception {
        Formation web = formation("Développement web GR");
        Groupe fullStack = groupe(web, "Full Stack 2026 GR");
        Utilisateur awa = participant("Awa");
        Utilisateur referent = utilisateur("Paul", "Kaboré", Role.PARTICIPANT, StatutCompte.ACTIF);
        Utilisateur moderatrice = utilisateur("Fatimata", "Zongo", Role.PARTICIPANT, StatutCompte.ACTIF);
        membre(fullStack, awa, RoleGroupe.MEMBRE);
        membre(fullStack, moderatrice, RoleGroupe.MODERATEUR);
        membre(fullStack, referent, RoleGroupe.FORMATEUR_REFERENT);
        enLigne(referent);

        String reponse = mockMvc.perform(get("/groupes/{id}", fullStack.getId()).with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.intitule").value("Full Stack 2026 GR"))
                .andExpect(jsonPath("$.description").value("Promotion de test"))
                .andExpect(jsonPath("$.dateCreation").exists())
                .andExpect(jsonPath("$.nombreMembres").value(3))
                // Le formateur référent, et Awa elle-même : sa requête la rend « en ligne »
                .andExpect(jsonPath("$.nombreEnLigne").value(2))
                .andExpect(jsonPath("$.monRole").value("MEMBRE"))
                .andExpect(jsonPath("$.encadrement.length()").value(2))
                .andExpect(jsonPath("$.encadrement[0].nom").value("Kaboré"))
                .andExpect(jsonPath("$.encadrement[0].role").value("FORMATEUR_REFERENT"))
                .andExpect(jsonPath("$.encadrement[0].enLigne").value(true))
                .andExpect(jsonPath("$.encadrement[1].role").value("MODERATEUR"))
                .andReturn().getResponse().getContentAsString();
        assertThat(reponse).doesNotContain("@exemple.com").doesNotContain("derniereActivite");
    }

    @Test
    void unParticipantNonMembreRecoit404SurLeDetailEtLesMembres() throws Exception {
        Groupe fullStack = groupe(formation("Développement web GR"), "Full Stack 2026 GR");
        Utilisateur intrus = participant("Intrus");

        mockMvc.perform(get("/groupes/{id}", fullStack.getId()).with(connecte(intrus)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Groupe introuvable."));
        mockMvc.perform(get("/groupes/{id}/membres", fullStack.getId()).with(connecte(intrus)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/groupes/{id}", 999_999L).with(connecte(admin("Admin"))))
                .andExpect(status().isNotFound());
    }

    @Test
    void membresPaginesFiltresParRoleEtEnLigne() throws Exception {
        Groupe fullStack = groupe(formation("Développement web GR"), "Full Stack 2026 GR");
        Utilisateur awa = participant("Awa");
        Utilisateur moussa = utilisateur("Moussa", "Sawadogo", Role.PARTICIPANT, StatutCompte.ACTIF);
        Utilisateur issa = utilisateur("Issa", "Ouédraogo", Role.PARTICIPANT, StatutCompte.ACTIF);
        membre(fullStack, awa, RoleGroupe.MEMBRE);
        membre(fullStack, moussa, RoleGroupe.MEMBRE);
        membre(fullStack, issa, RoleGroupe.INTERVENANT);
        enLigne(moussa);

        mockMvc.perform(get("/groupes/{id}/membres", fullStack.getId()).param("size", "2").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].role").value("INTERVENANT"))
                .andExpect(jsonPath("$.content[0].email").doesNotExist())
                .andExpect(jsonPath("$.content[0].derniereActivite").doesNotExist());
        mockMvc.perform(get("/groupes/{id}/membres", fullStack.getId()).param("role", "MEMBRE").with(connecte(awa)))
                .andExpect(jsonPath("$.totalElements").value(2));
        // En ligne : Moussa, et Awa elle-même (sa requête la rend « en ligne ») ; pas Issa
        mockMvc.perform(get("/groupes/{id}/membres", fullStack.getId()).param("enLigne", "true").with(connecte(awa)))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[?(@.nom == 'Sawadogo')].enLigne").value(true))
                .andExpect(jsonPath("$.content[?(@.nom == 'Ouédraogo')]").isEmpty());
        mockMvc.perform(get("/groupes/{id}/membres", fullStack.getId()).param("role", "CHEF").with(connecte(awa)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void lesComptesNonActifsNeComptentPasEtNeSontVusQueParLAdministrateur() throws Exception {
        Groupe fullStack = groupe(formation("Développement web GR"), "Full Stack 2026 GR");
        Utilisateur awa = participant("Awa");
        Utilisateur administrateur = admin("Admin");
        Utilisateur suspendu = utilisateur("Rose", "Suspendue", Role.PARTICIPANT, StatutCompte.SUSPENDU_INACTIF);
        Utilisateur invite = utilisateur("Paul", "Invite", Role.PARTICIPANT, StatutCompte.INVITATION_ENVOYEE);
        membre(fullStack, awa, RoleGroupe.MEMBRE);
        membre(fullStack, suspendu, RoleGroupe.FORMATEUR);
        membre(fullStack, invite, RoleGroupe.MEMBRE);
        enLigne(suspendu);

        // Seule Awa compte (et elle est en ligne, puisqu'elle fait la requête)
        mockMvc.perform(get("/groupes").with(connecte(awa)))
                .andExpect(jsonPath("$.content[0].nombreMembres").value(1))
                .andExpect(jsonPath("$.content[0].nombreEnLigne").value(1));
        mockMvc.perform(get("/groupes/{id}", fullStack.getId()).with(connecte(awa)))
                .andExpect(jsonPath("$.nombreMembres").value(1))
                .andExpect(jsonPath("$.nombreEnLigne").value(1))
                .andExpect(jsonPath("$.encadrement.length()").value(0));
        mockMvc.perform(get("/groupes/{id}/membres", fullStack.getId()).with(connecte(awa)))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].prenom").value("Awa"))
                .andExpect(jsonPath("$.content[0].statutCompte").doesNotExist());

        // L'administrateur voit les trois membres et leur statut, mais les mêmes compteurs
        mockMvc.perform(get("/groupes/{id}", fullStack.getId()).with(connecte(administrateur)))
                .andExpect(jsonPath("$.nombreMembres").value(1))
                .andExpect(jsonPath("$.encadrement[0].statutCompte").value("SUSPENDU_INACTIF"));
        mockMvc.perform(get("/groupes/{id}/membres", fullStack.getId()).with(connecte(administrateur)))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[0].nom").value("Suspendue"))
                .andExpect(jsonPath("$.content[0].statutCompte").value("SUSPENDU_INACTIF"))
                .andExpect(jsonPath("$.content[0].enLigne").value(false))
                .andExpect(jsonPath("$.content[?(@.nom == 'Invite')].statutCompte").value("INVITATION_ENVOYEE"))
                .andExpect(jsonPath("$.content[?(@.nom == 'Participant')].statutCompte").value("ACTIF"));
        mockMvc.perform(get("/groupes/{id}/membres", fullStack.getId()).param("enLigne", "true")
                .with(connecte(administrateur)))
                .andExpect(jsonPath("$.content[?(@.nom == 'Suspendue')]").isEmpty());
    }

    @Test
    void sansJetonLesGroupesRepondent401() throws Exception {
        mockMvc.perform(get("/groupes")).andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------ administration

    @Test
    void lAdministrateurCreeModifieEtSupprimeUnGroupe() throws Exception {
        Formation web = formation("Développement web GR");
        Formation data = formation("Data GR");
        Utilisateur administrateur = admin("Admin");

        String reponse = mockMvc.perform(post("/groupes").with(connecte(administrateur))
                .contentType(MediaType.APPLICATION_JSON).content(json(web.getId(), "  Full Stack 2026 GR ", " ")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.intitule").value("Full Stack 2026 GR"))
                .andExpect(jsonPath("$.description").value((Object) null))
                .andExpect(jsonPath("$.nombreMembres").value(0))
                .andReturn().getResponse().getContentAsString();
        Long id = Long.valueOf(reponse.replaceAll("^\\{\"id\":(\\d+).*$", "$1"));

        mockMvc.perform(put("/groupes/{id}", id).with(connecte(administrateur))
                .contentType(MediaType.APPLICATION_JSON).content(json(data.getId(), "Data 2026 GR", "Nouvelle")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.intitule").value("Data 2026 GR"))
                .andExpect(jsonPath("$.formation.id").value(data.getId()))
                .andExpect(jsonPath("$.description").value("Nouvelle"));

        mockMvc.perform(delete("/groupes/{id}", id).with(connecte(administrateur)))
                .andExpect(status().isNoContent());
        assertThat(groupeDepot.existsById(id)).isFalse();
    }

    @Test
    void creationRefuseeSiInvalideFormationInconnueOuIntituleDejaPris() throws Exception {
        Formation web = formation("Développement web GR");
        groupe(web, "Full Stack 2026 GR");
        Utilisateur administrateur = admin("Admin");

        mockMvc.perform(post("/groupes").with(connecte(administrateur))
                .contentType(MediaType.APPLICATION_JSON).content(json(web.getId(), " ", null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.champs[0].champ").value("intitule"));
        mockMvc.perform(post("/groupes").with(connecte(administrateur))
                .contentType(MediaType.APPLICATION_JSON).content("{\"intitule\":\"Sans formation\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/groupes").with(connecte(administrateur))
                .contentType(MediaType.APPLICATION_JSON).content(json(999_999L, "Orphelin GR", null)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Formation introuvable."));
        mockMvc.perform(post("/groupes").with(connecte(administrateur))
                .contentType(MediaType.APPLICATION_JSON).content(json(web.getId(), "FULL STACK 2026 gr", null)))
                .andExpect(status().isConflict());
    }

    @Test
    void unGroupeQuiADesMembresNePeutPasEtreSupprime() throws Exception {
        Groupe fullStack = groupe(formation("Développement web GR"), "Full Stack 2026 GR");
        membre(fullStack, participant("Awa"), RoleGroupe.MEMBRE);

        mockMvc.perform(delete("/groupes/{id}", fullStack.getId()).with(connecte(admin("Admin"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Impossible de supprimer ce groupe : il a encore des membres."));
    }

    @Test
    void uneFormationQuiADesGroupesNePeutPasEtreSupprimee() throws Exception {
        Formation web = formation("Développement web GR");
        groupe(web, "Full Stack 2026 GR");

        mockMvc.perform(delete("/formations/{id}", web.getId()).with(connecte(admin("Admin"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("Impossible de supprimer cette formation : des groupes y sont rattachés."));
    }

    @Test
    void lAdministrateurAjouteChangeLeRoleEtRetireUnMembre() throws Exception {
        Groupe fullStack = groupe(formation("Développement web GR"), "Full Stack 2026 GR");
        Utilisateur administrateur = admin("Admin");
        Utilisateur invite = utilisateur("Paul", "Invite", Role.PARTICIPANT, StatutCompte.INVITATION_ENVOYEE);
        String url = "/groupes/" + fullStack.getId() + "/membres";

        mockMvc.perform(post(url).with(connecte(administrateur)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"utilisateurId\":" + invite.getId() + ",\"role\":\"MEMBRE\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.utilisateurId").value(invite.getId()))
                .andExpect(jsonPath("$.role").value("MEMBRE"))
                .andExpect(jsonPath("$.email").doesNotExist());

        mockMvc.perform(patch(url + "/" + invite.getId()).with(connecte(administrateur))
                .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"FORMATEUR\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("FORMATEUR"));
        assertThat(membreDepot.findById(new MembreGroupeId(fullStack.getId(), invite.getId())))
                .get().extracting(MembreGroupe::getRole).isEqualTo(RoleGroupe.FORMATEUR);

        mockMvc.perform(delete(url + "/" + invite.getId()).with(connecte(administrateur)))
                .andExpect(status().isNoContent());
        assertThat(membreDepot.existsById(new MembreGroupeId(fullStack.getId(), invite.getId()))).isFalse();
    }

    @Test
    void ajoutRefuseSiCompteSuspenduInconnuDejaMembreOuRoleManquant() throws Exception {
        Groupe fullStack = groupe(formation("Développement web GR"), "Full Stack 2026 GR");
        Utilisateur administrateur = admin("Admin");
        Utilisateur awa = participant("Awa");
        Utilisateur suspendu = utilisateur("Rose", "Suspendue", Role.PARTICIPANT, StatutCompte.SUSPENDU_INACTIF);
        membre(fullStack, awa, RoleGroupe.MEMBRE);
        String url = "/groupes/" + fullStack.getId() + "/membres";

        mockMvc.perform(post(url).with(connecte(administrateur)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"utilisateurId\":" + suspendu.getId() + ",\"role\":\"MEMBRE\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post(url).with(connecte(administrateur)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"utilisateurId\":999999,\"role\":\"MEMBRE\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post(url).with(connecte(administrateur)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"utilisateurId\":" + awa.getId() + ",\"role\":\"MEMBRE\"}"))
                .andExpect(status().isConflict());
        mockMvc.perform(post(url).with(connecte(administrateur)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"utilisateurId\":" + awa.getId() + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.champs[0].champ").value("role"));
        mockMvc.perform(post(url).with(connecte(administrateur)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"utilisateurId\":" + awa.getId() + ",\"role\":\"CHEF\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/groupes/999999/membres").with(connecte(administrateur))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"utilisateurId\":" + awa.getId() + ",\"role\":\"MEMBRE\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void changerOuRetirerUnNonMembreRenvoie404() throws Exception {
        Groupe fullStack = groupe(formation("Développement web GR"), "Full Stack 2026 GR");
        Utilisateur administrateur = admin("Admin");
        Utilisateur awa = participant("Awa");
        String url = "/groupes/" + fullStack.getId() + "/membres/" + awa.getId();

        mockMvc.perform(patch(url).with(connecte(administrateur))
                .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"MEMBRE\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Cette personne n'est pas membre du groupe."));
        mockMvc.perform(delete(url).with(connecte(administrateur)))
                .andExpect(status().isNotFound());
    }

    @Test
    void unParticipantRecoit403SurToutesLesRoutesDAdministration() throws Exception {
        Formation web = formation("Développement web GR");
        Groupe fullStack = groupe(web, "Full Stack 2026 GR");
        Utilisateur awa = participant("Awa");
        membre(fullStack, awa, RoleGroupe.MODERATEUR);
        String membre = "/groupes/" + fullStack.getId() + "/membres";

        mockMvc.perform(post("/groupes").with(connecte(awa)).contentType(MediaType.APPLICATION_JSON)
                .content(json(web.getId(), "Pirate GR", null))).andExpect(status().isForbidden());
        mockMvc.perform(put("/groupes/{id}", fullStack.getId()).with(connecte(awa))
                .contentType(MediaType.APPLICATION_JSON).content(json(web.getId(), "Pirate GR", null)))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/groupes/{id}", fullStack.getId()).with(connecte(awa)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(membre).with(connecte(awa)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"utilisateurId\":" + awa.getId() + ",\"role\":\"FORMATEUR\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch(membre + "/" + awa.getId()).with(connecte(awa))
                .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"FORMATEUR\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete(membre + "/" + awa.getId()).with(connecte(awa)))
                .andExpect(status().isForbidden());
        assertThat(membreDepot.findById(new MembreGroupeId(fullStack.getId(), awa.getId())))
                .get().extracting(MembreGroupe::getRole).isEqualTo(RoleGroupe.MODERATEUR);
    }
}
