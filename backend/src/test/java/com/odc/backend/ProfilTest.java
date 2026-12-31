package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
import com.odc.backend.entite.RoleGroupe;
import com.odc.backend.entite.Utilisateur;

/**
 * Profil enrichi (V8) : GET et PATCH /moi/profil, profil public avec groupes
 * communs, et téléphone jamais visible par un autre participant.
 */
class ProfilTest extends BaseMessagerieTest {

    private static final String NUMERO = "+22670123456";

    @Autowired
    private GroupeDepot groupeDepot;
    @Autowired
    private MembreGroupeDepot membreDepot;

    private Groupe groupe(Formation formation, String intitule) {
        return groupeDepot.saveAndFlush(new Groupe(formation, intitule, null, LocalDateTime.now()));
    }

    private void membre(Groupe groupe, Utilisateur utilisateur, RoleGroupe role) {
        membreDepot.saveAndFlush(new MembreGroupe(groupe, utilisateur, role, LocalDateTime.now()));
    }

    private Utilisateur avecProfil(Utilisateur utilisateur) {
        utilisateur.setBio("Formateur Java");
        utilisateur.setVille("Ouagadougou");
        utilisateur.setPays("Burkina Faso");
        utilisateur.setTelephone(NUMERO);
        return utilisateurDepot.saveAndFlush(utilisateur);
    }

    private org.springframework.test.web.servlet.ResultActions modifier(Utilisateur qui, String json)
            throws Exception {
        return mockMvc.perform(patch("/moi/profil").with(connecte(qui))
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    // ------------------------------------------------------------ mon profil

    @Test
    void jeRemplisPuisLisMonProfilAvecLeTelephoneMasque() throws Exception {
        Utilisateur awa = participant("Awa");

        String reponse = modifier(awa, """
                {"bio":"  Développeuse web ","ville":"Ouagadougou","pays":"Burkina Faso","telephone":"+226 70 12 34 56"}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bio").value("Développeuse web"))
                .andExpect(jsonPath("$.telephoneMasque").value("22 •• •• 56"))
                .andReturn().getResponse().getContentAsString();
        assertThat(reponse).doesNotContain("70123456");
        assertThat(utilisateurDepot.findById(awa.getId()).orElseThrow().getTelephone()).isEqualTo(NUMERO);

        mockMvc.perform(get("/moi/profil").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("awa@exemple.com"))
                .andExpect(jsonPath("$.ville").value("Ouagadougou"))
                .andExpect(jsonPath("$.pays").value("Burkina Faso"))
                .andExpect(jsonPath("$.telephoneMasque").value("22 •• •• 56"))
                .andExpect(jsonPath("$.telephone").doesNotExist());
    }

    @Test
    void uneChaineVideEffaceEtUnChampAbsentNeChangePas() throws Exception {
        Utilisateur awa = avecProfil(participant("Awa"));

        modifier(awa, "{\"ville\":\"\",\"telephone\":\"\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ville").value((Object) null))
                .andExpect(jsonPath("$.telephoneMasque").value((Object) null))
                .andExpect(jsonPath("$.bio").value("Formateur Java"))
                .andExpect(jsonPath("$.pays").value("Burkina Faso"));
    }

    @Test
    void unAdministrateurAussiAAccesASonProfil() throws Exception {
        Utilisateur administrateur = admin("Admin");

        modifier(administrateur, "{\"bio\":\"Responsable ODC\",\"ville\":\"Ouagadougou\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.bio").value("Responsable ODC"));
        mockMvc.perform(get("/moi/profil").with(connecte(administrateur)))
                .andExpect(status().isOk());
        // Les autres adresses /moi/** restent réservées aux participants
        mockMvc.perform(get("/moi/favoris").with(connecte(administrateur)))
                .andExpect(status().isForbidden());
    }

    @Test
    void refuseUneBioTropLongueEtUnTelephoneInvalide() throws Exception {
        Utilisateur awa = participant("Awa");

        modifier(awa, "{\"bio\":\"" + "a".repeat(501) + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.champs[0].champ").value("bio"));
        modifier(awa, "{\"ville\":\"" + "v".repeat(101) + "\"}")
                .andExpect(status().isBadRequest());
        modifier(awa, "{\"telephone\":\"77-12-34\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Le téléphone doit contenir 8 à 15 chiffres, avec un « + » facultatif au début."));
        modifier(awa, "{\"telephone\":\"1234567\"}")
                .andExpect(status().isBadRequest());
        assertThat(utilisateurDepot.findById(awa.getId()).orElseThrow().getBio()).isNull();
    }

    @Test
    void unNumeroDejaPrisRenvoie409SansDireAQui() throws Exception {
        avecProfil(participant("Moussa"));
        Utilisateur awa = participant("Awa");

        String reponse = modifier(awa, "{\"telephone\":\"+226 70 12 34 56\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Ce numéro de téléphone est déjà utilisé."))
                .andReturn().getResponse().getContentAsString();
        assertThat(reponse).doesNotContain("Moussa").doesNotContain("moussa");
    }

    @Test
    void sansJetonMonProfilRepond401() throws Exception {
        mockMvc.perform(get("/moi/profil")).andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------ profil public

    @Test
    void leProfilPublicMontreBioVillePaysEtAucunGroupeCommun() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur moussa = avecProfil(participant("Moussa"));

        mockMvc.perform(get("/membres/{id}", moussa.getId()).with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bio").value("Formateur Java"))
                .andExpect(jsonPath("$.ville").value("Ouagadougou"))
                .andExpect(jsonPath("$.pays").value("Burkina Faso"))
                .andExpect(jsonPath("$.groupesCommuns.length()").value(0));
    }

    @Test
    void lesGroupesCommunsDonnentLeRoleDeLAutre() throws Exception {
        Formation web = formation("Développement web PR");
        Groupe fullStack = groupe(web, "Full Stack 2026 PR");
        Groupe autre = groupe(web, "Full Stack 2025 PR");
        Groupe seulementLui = groupe(web, "Data 2026 PR");
        Utilisateur awa = participant("Awa");
        Utilisateur paul = participant("Paul");
        membre(fullStack, awa, RoleGroupe.MEMBRE);
        membre(fullStack, paul, RoleGroupe.FORMATEUR_REFERENT);
        membre(autre, awa, RoleGroupe.MODERATEUR);
        membre(autre, paul, RoleGroupe.INTERVENANT);
        membre(seulementLui, paul, RoleGroupe.FORMATEUR);

        mockMvc.perform(get("/membres/{id}", paul.getId()).with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groupesCommuns.length()").value(2))
                .andExpect(jsonPath("$.groupesCommuns[0].intitule").value("Full Stack 2025 PR"))
                .andExpect(jsonPath("$.groupesCommuns[0].role").value("INTERVENANT"))
                .andExpect(jsonPath("$.groupesCommuns[1].intitule").value("Full Stack 2026 PR"))
                .andExpect(jsonPath("$.groupesCommuns[1].role").value("FORMATEUR_REFERENT"));
        // Sur son propre profil : aucun groupe commun
        mockMvc.perform(get("/membres/{id}", awa.getId()).with(connecte(awa)))
                .andExpect(jsonPath("$.relation").value("MOI"))
                .andExpect(jsonPath("$.groupesCommuns.length()").value(0));
    }

    // ------------------------------------------------------ téléphone privé

    @Test
    void leTelephoneNApparaitJamaisPourUnAutreParticipantMaisEnClairPourLAdmin() throws Exception {
        Groupe fullStack = groupe(formation("Développement web PR"), "Full Stack 2026 PR");
        Utilisateur awa = participant("Awa");
        Utilisateur moussa = avecProfil(participant("Moussa"));
        membre(fullStack, awa, RoleGroupe.MEMBRE);
        membre(fullStack, moussa, RoleGroupe.FORMATEUR);

        String[] reponses = {
            mockMvc.perform(get("/membres").with(connecte(awa)))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),
            mockMvc.perform(get("/membres/{id}", moussa.getId()).with(connecte(awa)))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),
            mockMvc.perform(get("/groupes").with(connecte(awa)))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),
            mockMvc.perform(get("/groupes/{id}", fullStack.getId()).with(connecte(awa)))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),
            mockMvc.perform(get("/groupes/{id}/membres", fullStack.getId()).with(connecte(awa)))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString() };
        for (String reponse : reponses) {
            assertThat(reponse).doesNotContain("70123456").doesNotContain("telephone").doesNotContain("•");
        }
        // Moussa figure bien dans l'annuaire, son profil, le détail et les membres du groupe
        for (int i : new int[] { 0, 1, 3, 4 }) {
            assertThat(reponses[i]).contains("Moussa");
        }

        mockMvc.perform(get("/participants").with(connecte(admin("Admin"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.id == " + moussa.getId() + ")].telephone").value(NUMERO));
    }
}
