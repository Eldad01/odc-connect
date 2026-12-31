package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import com.jayway.jsonpath.JsonPath;
import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;

/** GET /admin/tableau-de-bord (lot 10). */
class TableauDeBordTest extends BaseMessagerieTest {

    @Autowired
    private GroupeDepot groupeDepot;

    private Map<String, Object> tableau(Utilisateur admin) throws Exception {
        String json = mockMvc.perform(get("/admin/tableau-de-bord").with(connecte(admin))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$");
    }

    private static long delta(Map<String, Object> apres, Map<String, Object> avant, String champ) {
        return ((Number) apres.get(champ)).longValue() - ((Number) avant.get(champ)).longValue();
    }

    private long demande(Utilisateur moi, Groupe groupe) throws Exception {
        String json = mockMvc.perform(post("/groupes/{id}/demandes", groupe.getId()).with(connecte(moi)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }

    private long signalement(Utilisateur auteur, Utilisateur cible, String categorie) throws Exception {
        String json = mockMvc.perform(post("/signalements").with(connecte(auteur)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"membreId\":" + cible.getId() + ",\"categorie\":\"" + categorie + "\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }

    private void evenement(Utilisateur organisateur, LocalDateTime debut, LocalDateTime fin) {
        jdbc.update("INSERT INTO evenement (titre, type, debut, fin, format, lien_visio, organisateur_id) "
                + "VALUES ('Atelier', 'ATELIER', ?, ?, 'EN_LIGNE', 'https://visio.exemple.com/x', ?)",
                debut, fin, organisateur.getId());
    }

    @Test
    void donneLesChiffresEtLesListesEnUneReponse() throws Exception {
        Utilisateur chef = admin("Chef");
        Map<String, Object> avant = tableau(chef);
        LocalDateTime maintenant = LocalDateTime.now();

        Groupe groupe = groupeDepot.saveAndFlush(new Groupe(formation("Web tableau"), "Full Stack 2026 TB", null,
                maintenant));
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        Utilisateur kadi = participant("Kadi");
        Utilisateur lea = participant("Lea");
        Utilisateur moussa = participant("Moussa");
        utilisateur("Invite", "Test", Role.PARTICIPANT, StatutCompte.INVITATION_ENVOYEE);
        long[] demandes = { demande(awa, groupe), demande(ben, groupe), demande(kadi, groupe), demande(lea, groupe),
                demande(moussa, groupe) };
        for (int i = 0; i < demandes.length; i++) {
            jdbc.update("UPDATE demande_adhesion SET date_demande = ? WHERE id = ?",
                    LocalDateTime.of(2000, 1, 1 + i, 9, 0), demandes[i]);
        }
        long grave = signalement(awa, ben, "HARCELEMENT");
        long simple = signalement(ben, kadi, "SPAM");
        long ancien = signalement(kadi, lea, "SPAM");
        jdbc.update("UPDATE signalement SET date_signalement = ? WHERE id = ?", LocalDateTime.of(2100, 1, 2, 9, 0), grave);
        jdbc.update("UPDATE signalement SET date_signalement = ? WHERE id = ?", LocalDateTime.of(2100, 1, 1, 9, 0), simple);

        // Activité : en ligne, inactif depuis 7 mois, jamais actif mais créé il y a 7 mois, actif hier.
        jdbc.update("UPDATE utilisateur SET derniere_activite = ? WHERE id = ?", maintenant, awa.getId());
        jdbc.update("UPDATE utilisateur SET derniere_activite = ? WHERE id = ?", maintenant.minusMonths(7), ben.getId());
        jdbc.update("UPDATE utilisateur SET derniere_activite = NULL, date_creation = ? WHERE id = ?",
                maintenant.minusMonths(7), kadi.getId());
        jdbc.update("UPDATE utilisateur SET derniere_activite = ? WHERE id = ?", maintenant.minusDays(1), lea.getId());
        jdbc.update("UPDATE utilisateur SET derniere_activite = ? WHERE id = ?", maintenant.minusDays(1), moussa.getId());

        // Événements : en cours (compte), terminé (ne compte pas), dans 40 jours (mois suivant : ne compte pas).
        evenement(chef, maintenant.minusHours(1), maintenant.plusHours(1));
        evenement(chef, maintenant.minusHours(3), maintenant.minusHours(2));
        evenement(chef, maintenant.plusDays(40), maintenant.plusDays(40).plusHours(2));

        Map<String, Object> apres = tableau(chef);
        assertThat(delta(apres, avant, "demandesAdhesionEnAttente")).isEqualTo(5);
        assertThat(delta(apres, avant, "signalementsATraiter")).isEqualTo(3);
        assertThat(delta(apres, avant, "signalementsPrioritaires")).isEqualTo(1);
        assertThat(delta(apres, avant, "membresActifs")).isEqualTo(5);
        assertThat(delta(apres, avant, "membresEnLigne")).isEqualTo(1); // Awa ; le compte de Chef était déjà en ligne avant
        assertThat(delta(apres, avant, "membresInactifsSixMois")).isEqualTo(2);
        assertThat(delta(apres, avant, "evenementsAVenirCeMois")).isEqualTo(1);

        List<Number> quatre = JsonPath.read(apres, "$.demandesEnAttente[*].id");
        assertThat(quatre.stream().map(Number::longValue)).containsExactly(demandes[0], demandes[1], demandes[2],
                demandes[3]);
        assertThat(JsonPath.<String>read(apres, "$.demandesEnAttente[0].groupe.intitule"))
                .isEqualTo("Full Stack 2026 TB");
        List<Number> deux = JsonPath.read(apres, "$.derniersSignalements[*].id");
        assertThat(deux.stream().map(Number::longValue)).containsExactly(grave, simple);
        assertThat(JsonPath.<String>read(apres, "$.derniersSignalements[0].motif")).isEqualTo("Harcèlement");
        assertThat(JsonPath.<Boolean>read(apres, "$.derniersSignalements[0].prioritaire")).isTrue();
        assertThat(ancien).isPositive();
    }

    @Test
    void reserveAuxAdministrateurs() throws Exception {
        mockMvc.perform(get("/admin/tableau-de-bord").with(connecte(participant("Awa")))).andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/tableau-de-bord")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/admin/tableau-de-bord").with(connecteAvecLeRole(participant("Ben"), Role.ADMIN)))
                .andExpect(jsonPath("$.demandesAdhesionEnAttente").doesNotExist());
    }
}
