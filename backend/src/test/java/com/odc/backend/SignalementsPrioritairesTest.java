package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.odc.backend.entite.CategorieSignalement;
import com.odc.backend.entite.Utilisateur;

/** Motifs en liste et signalements prioritaires (lot 10). */
class SignalementsPrioritairesTest extends BaseMessagerieTest {

    private ResultActions signaler(Utilisateur auteur, String corps) throws Exception {
        return mockMvc.perform(post("/signalements").with(connecte(auteur)).contentType(MediaType.APPLICATION_JSON)
                .content(corps));
    }

    private long id(ResultActions resultat) throws Exception {
        return ((Number) JsonPath.read(resultat.andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString(), "$.id")).longValue();
    }

    @Test
    void lesMotifsGravesSontPrioritaires() {
        assertThat(Arrays.stream(CategorieSignalement.values()).filter(CategorieSignalement::isGrave))
                .containsExactlyInAnyOrder(CategorieSignalement.HARCELEMENT, CategorieSignalement.CONTENU_ILLEGAL);
    }

    @Test
    void acceptLaCategorieLeTexteFacultatifEtLAncienMotifLibre() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        Utilisateur kadi = participant("Kadi");
        Utilisateur lea = participant("Lea");

        signaler(awa, "{\"membreId\":" + ben.getId() + ",\"categorie\":\"FAUX_PROFIL\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.categorie").value("FAUX_PROFIL"))
                .andExpect(jsonPath("$.libelleCategorie").value("Faux profil"))
                .andExpect(jsonPath("$.motif").value("Faux profil"))
                .andExpect(jsonPath("$.prioritaire").value(false));
        signaler(awa, "{\"membreId\":" + kadi.getId() + ",\"categorie\":\"HARCELEMENT\",\"details\":\"  Messages répétés  \"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.motif").value("Messages répétés"))
                .andExpect(jsonPath("$.prioritaire").value(true));
        signaler(awa, "{\"membreId\":" + lea.getId() + ",\"motif\":\"Comportement étrange\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.categorie").value("AUTRE"))
                .andExpect(jsonPath("$.motif").value("Comportement étrange"));
        signaler(ben, "{\"membreId\":" + lea.getId() + ",\"categorie\":\"AUTRE\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Précisez le motif quand vous choisissez « Autre »."));
        signaler(ben, "{\"membreId\":" + lea.getId() + ",\"categorie\":\"SPAM\",\"details\":\"" + "m".repeat(501) + "\"}")
                .andExpect(status().isBadRequest());
        signaler(ben, "{\"membreId\":" + lea.getId() + ",\"categorie\":\"INCONNU\"}").andExpect(status().isBadRequest());
        signaler(ben, "{\"membreId\":" + lea.getId() + "}").andExpect(status().isBadRequest());
    }

    @Test
    void troisAuteursSurLaMemeCibleRendentLeSignalementPrioritaireEtLaListeLesMetEnPremier() throws Exception {
        Utilisateur cible = participant("Cible");
        Utilisateur autreCible = participant("Autre");
        Utilisateur chef = admin("Chef");
        long ancien = id(signaler(participant("Zoe"), "{\"membreId\":" + autreCible.getId() + ",\"categorie\":\"SPAM\"}"));
        jdbc.update("UPDATE signalement SET date_signalement = date_signalement - INTERVAL '3 days' WHERE id = ?", ancien);
        long un = id(signaler(participant("Awa"), "{\"membreId\":" + cible.getId() + ",\"categorie\":\"SPAM\"}"));
        long deux = id(signaler(participant("Ben"), "{\"membreId\":" + cible.getId() + ",\"categorie\":\"SPAM\"}"));
        mockMvc.perform(get("/signalements").param("statut", "OUVERT").param("size", "100").with(connecte(chef)))
                .andExpect(status().isOk());
        long trois = id(signaler(participant("Kadi"), "{\"membreId\":" + cible.getId() + ",\"categorie\":\"SPAM\"}"));

        String json = mockMvc.perform(get("/signalements").param("statut", "OUVERT").param("size", "100")
                .with(connecte(chef))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Number> ids = JsonPath.read(json, "$.content[*].id");
        List<Long> ordre = ids.stream().map(Number::longValue).filter(List.of(ancien, un, deux, trois)::contains).toList();
        assertThat(ordre).containsExactly(un, deux, trois, ancien);
        assertThat(JsonPath.<List<Boolean>>read(json, "$.content[?(@.id == " + un + ")].prioritaire")).containsExactly(true);
        assertThat(JsonPath.<List<Boolean>>read(json, "$.content[?(@.id == " + ancien + ")].prioritaire"))
                .containsExactly(false);

        // Une fois traité, un signalement n'est plus prioritaire ; les deux autres non plus (moins de 3 ouverts).
        mockMvc.perform(patch("/signalements/{id}", un).with(connecte(chef))).andExpect(status().isOk())
                .andExpect(jsonPath("$.prioritaire").value(false));
        String apres = mockMvc.perform(get("/signalements").param("statut", "OUVERT").param("size", "100")
                .with(connecte(chef))).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<Boolean>>read(apres, "$.content[?(@.id == " + deux + ")].prioritaire"))
                .containsExactly(false);
    }

    @Test
    void unMemeAuteurQuiSignaleTroisMessagesDifferentsNeRendRienPrioritaire() throws Exception {
        Utilisateur cible = participant("Cible");
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        signaler(awa, "{\"membreId\":" + cible.getId() + ",\"categorie\":\"SPAM\"}").andExpect(status().isCreated());
        // le même auteur ne peut pas en ouvrir un second (409) : deux auteurs ne suffisent pas
        signaler(awa, "{\"membreId\":" + cible.getId() + ",\"categorie\":\"SPAM\"}").andExpect(status().isConflict());
        signaler(ben, "{\"membreId\":" + cible.getId() + ",\"categorie\":\"SPAM\"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.prioritaire").value(false));
    }
}
