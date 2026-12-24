package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.Test;

import com.odc.backend.entite.Utilisateur;

/**
 * Statut « en ligne » : après une requête authentifiée, la dernière activité est
 * notée, au plus une fois par minute, et jamais sur /auth/**.
 */
class StatutEnLigneTest extends BaseMessagerieTest {

    @Test
    void uneRequeteAuthentifieeNoteLActivite() throws Exception {
        Utilisateur awa = participant("Awa");

        mockMvc.perform(get("/notifications/non-lues").with(connecte(awa))).andExpect(status().isOk());

        assertThat(derniereActivite(awa)).isCloseTo(LocalDateTime.now(), within(10, ChronoUnit.SECONDS));
    }

    @Test
    void pasPlusDUneEcritureParMinute() throws Exception {
        Utilisateur awa = participant("Awa");
        LocalDateTime ilYa30Secondes = LocalDateTime.now().minusSeconds(30).truncatedTo(ChronoUnit.MILLIS);
        definirActivite(awa, ilYa30Secondes);

        mockMvc.perform(get("/notifications/non-lues").with(connecte(awa))).andExpect(status().isOk());

        assertThat(derniereActivite(awa)).isEqualTo(ilYa30Secondes);
    }

    @Test
    void uneActiviteDePlusDUneMinuteEstRemplacee() throws Exception {
        Utilisateur awa = participant("Awa");
        definirActivite(awa, LocalDateTime.now().minusSeconds(90));

        mockMvc.perform(get("/notifications/non-lues").with(connecte(awa))).andExpect(status().isOk());

        assertThat(derniereActivite(awa)).isCloseTo(LocalDateTime.now(), within(10, ChronoUnit.SECONDS));
    }

    @Test
    void lesAdressesAuthNeComptentPas() throws Exception {
        Utilisateur awa = participant("Awa");

        mockMvc.perform(post("/auth/deconnexion").with(connecte(awa)));

        assertThat(derniereActivite(awa)).isNull();
    }

    @Test
    void uneRequeteRefuseeSansJetonNeNoteRien() throws Exception {
        Utilisateur awa = participant("Awa");

        mockMvc.perform(get("/notifications/non-lues")).andExpect(status().isUnauthorized());

        assertThat(derniereActivite(awa)).isNull();
    }

    private LocalDateTime derniereActivite(Utilisateur utilisateur) {
        return jdbc.queryForObject("SELECT derniere_activite FROM utilisateur WHERE id = ?", LocalDateTime.class,
                utilisateur.getId());
    }

    private void definirActivite(Utilisateur utilisateur, LocalDateTime moment) {
        entityManager.flush();
        jdbc.update("UPDATE utilisateur SET derniere_activite = ? WHERE id = ?", moment, utilisateur.getId());
    }
}
