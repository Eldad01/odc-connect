package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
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

/** Demandes d'adhésion à un groupe (lot 10). */
class AdhesionsTest extends BaseMessagerieTest {

    @Autowired
    private GroupeDepot groupeDepot;
    @Autowired
    private MembreGroupeDepot membreDepot;

    private Groupe groupe(Formation formation, String intitule) {
        return groupeDepot.saveAndFlush(new Groupe(formation, intitule, "Promotion de test", LocalDateTime.now()));
    }

    private void membre(Groupe groupe, Utilisateur utilisateur) {
        membreDepot.saveAndFlush(new MembreGroupe(groupe, utilisateur, RoleGroupe.MEMBRE, LocalDateTime.now()));
    }

    private ResultActions demander(Utilisateur moi, Groupe groupe, String corps) throws Exception {
        return mockMvc.perform(post("/groupes/{id}/demandes", groupe.getId()).with(connecte(moi))
                .contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    private long idDemande(Utilisateur moi, Groupe groupe) throws Exception {
        String json = demander(moi, groupe, "{\"message\":\"Je suis de la promo\"}").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }

    private ResultActions traiter(Utilisateur admin, long demandeId, String corps) throws Exception {
        return mockMvc.perform(patch("/demandes-adhesion/{id}", demandeId).with(connecte(admin))
                .contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    @Test
    void listeLesGroupesARejoindreAvecLeNombreDeMembresActifsEtLaDemandeEnCours() throws Exception {
        Formation web = formation("Web adhésions");
        Formation data = formation("Data adhésions");
        Groupe fullStack = groupe(web, "Full Stack 2026 AD");
        Groupe mien = groupe(web, "Full Stack 2025 AD");
        Groupe analyse = groupe(data, "Data 2026 AD");
        Utilisateur awa = participant("Awa");
        membre(mien, awa);
        membre(fullStack, participant("Ben"));
        membre(fullStack, utilisateur("Invite", "Test", Role.PARTICIPANT, StatutCompte.INVITATION_ENVOYEE));
        idDemande(awa, analyse);

        mockMvc.perform(get("/groupes/a-rejoindre").param("formation", web.getId().toString()).with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].intitule").value("Full Stack 2026 AD"))
                .andExpect(jsonPath("$.content[0].formation.intitule").value("Web adhésions"))
                .andExpect(jsonPath("$.content[0].nombreMembres").value(1))
                .andExpect(jsonPath("$.content[0].demandeEnAttente").value(false))
                .andExpect(jsonPath("$.content[0].description").doesNotExist());
        mockMvc.perform(get("/groupes/a-rejoindre").param("formation", data.getId().toString()).with(connecte(awa)))
                .andExpect(jsonPath("$.content[0].demandeEnAttente").value(true))
                .andExpect(jsonPath("$.content[0].nombreMembres").value(0));
        mockMvc.perform(get("/groupes/a-rejoindre").with(connecte(admin("Chef")))).andExpect(status().isForbidden());
    }

    @Test
    void refuseLesDoublonsLesMembresEtLesDemandesInvalides() throws Exception {
        Groupe groupe = groupe(formation("Web doublons"), "Full Stack 2026 DB");
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        membre(groupe, ben);

        demander(awa, groupe, "{\"message\":\"  Bonjour  \"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.statut").value("EN_ATTENTE"))
                .andExpect(jsonPath("$.message").value("Bonjour"))
                .andExpect(jsonPath("$.demandeur.prenom").value("Awa"))
                .andExpect(jsonPath("$.demandeur.email").doesNotExist());
        demander(awa, groupe, "{}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Vous avez déjà une demande en attente pour ce groupe."));
        demander(ben, groupe, "{}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Vous êtes déjà membre de ce groupe."));
        demander(participant("Kadi"), groupe, "{\"message\":\"" + "m".repeat(501) + "\"}")
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/groupes/{id}/demandes", 999999).with(connecte(awa))).andExpect(status().isNotFound());
        demander(admin("Chef"), groupe, "{}").andExpect(status().isForbidden());
    }

    @Test
    void accepterAjouteLaPersonneAuGroupeCommeMembre() throws Exception {
        Groupe groupe = groupe(formation("Web acceptation"), "Full Stack 2026 AC");
        Utilisateur awa = participant("Awa");
        Utilisateur chef = admin("Chef");
        long id = idDemande(awa, groupe);

        traiter(chef, id, "{\"decision\":\"ACCEPTEE\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("ACCEPTEE"))
                .andExpect(jsonPath("$.traitePar.prenom").value("Chef"))
                .andExpect(jsonPath("$.motifRefus").doesNotExist());
        MembreGroupe adhesion = membreDepot.findById(new MembreGroupeId(groupe.getId(), awa.getId())).orElseThrow();
        assertThat(adhesion.getRole()).isEqualTo(RoleGroupe.MEMBRE);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM periode_parcours pp JOIN parcours p ON p.id = pp.parcours_id "
                + "WHERE p.participant_id = ?", Long.class, awa.getId())).isZero();
        traiter(chef, id, "{\"decision\":\"REFUSEE\"}").andExpect(status().isConflict());
        mockMvc.perform(get("/groupes/{id}", groupe.getId()).with(connecte(awa))).andExpect(status().isOk());
    }

    @Test
    void refuserGardeLeMotifEtImposeTrenteJoursAvantUneNouvelleDemande() throws Exception {
        Groupe groupe = groupe(formation("Web refus"), "Full Stack 2026 RF");
        Utilisateur awa = participant("Awa");
        Utilisateur chef = admin("Chef");
        long id = idDemande(awa, groupe);

        traiter(chef, id, "{\"decision\":\"REFUSEE\",\"motif\":\"  Promotion complète  \"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("REFUSEE"))
                .andExpect(jsonPath("$.motifRefus").value("Promotion complète"));
        assertThat(membreDepot.existsById(new MembreGroupeId(groupe.getId(), awa.getId()))).isFalse();
        demander(awa, groupe, "{}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.startsWith(
                        "Votre dernière demande a été refusée : vous pourrez en envoyer une nouvelle à partir du ")));

        jdbc.update("UPDATE demande_adhesion SET date_traitement = date_traitement - INTERVAL '31 days' WHERE id = ?", id);
        demander(awa, groupe, "{}").andExpect(status().isCreated());
    }

    @Test
    void refuseLesDecisionsInvalidesEtLesComptesQuiNeSontPlusActifs() throws Exception {
        Groupe groupe = groupe(formation("Web décisions"), "Full Stack 2026 DE");
        Utilisateur awa = participant("Awa");
        Utilisateur chef = admin("Chef");
        long id = idDemande(awa, groupe);

        traiter(chef, id, "{}").andExpect(status().isBadRequest());
        traiter(chef, id, "{\"decision\":\"EN_ATTENTE\"}").andExpect(status().isBadRequest());
        traiter(chef, id, "{\"decision\":\"REFUSEE\",\"motif\":\"" + "m".repeat(501) + "\"}")
                .andExpect(status().isBadRequest());
        traiter(chef, 999999, "{\"decision\":\"ACCEPTEE\"}").andExpect(status().isNotFound());
        traiter(participant("Ben"), id, "{\"decision\":\"ACCEPTEE\"}").andExpect(status().isForbidden());

        awa.setStatut(StatutCompte.SUSPENDU_INACTIF);
        utilisateurDepot.saveAndFlush(awa);
        traiter(chef, id, "{\"decision\":\"ACCEPTEE\"}").andExpect(status().isConflict());
    }

    @Test
    void listeLesDemandesEnAttenteDAbordLaPlusAncienneEnPremier() throws Exception {
        Groupe groupe = groupe(formation("Web liste"), "Full Stack 2026 LI");
        Utilisateur chef = admin("Chef");
        long recente = idDemande(participant("Awa"), groupe);
        long ancienne = idDemande(participant("Ben"), groupe);
        long traitee = idDemande(participant("Kadi"), groupe);
        jdbc.update("UPDATE demande_adhesion SET date_demande = date_demande - INTERVAL '2 days' WHERE id = ?", ancienne);
        jdbc.update("UPDATE demande_adhesion SET date_demande = date_demande - INTERVAL '5 days' WHERE id = ?", traitee);
        traiter(chef, traitee, "{\"decision\":\"REFUSEE\"}").andExpect(status().isOk());

        String json = mockMvc.perform(get("/demandes-adhesion").param("size", "100").with(connecte(chef)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Number> ids = JsonPath.read(json, "$.content[*].id");
        List<Long> ordre = ids.stream().map(Number::longValue).filter(i -> List.of(recente, ancienne, traitee).contains(i))
                .toList();
        assertThat(ordre).containsExactly(ancienne, recente, traitee);
        mockMvc.perform(get("/demandes-adhesion").param("statut", "REFUSEE").with(connecte(chef)))
                .andExpect(jsonPath("$.content[*].statut").value(org.hamcrest.Matchers.everyItem(
                        org.hamcrest.Matchers.is("REFUSEE"))));
        mockMvc.perform(get("/demandes-adhesion").with(connecte(participant("Lea")))).andExpect(status().isForbidden());
    }
}
