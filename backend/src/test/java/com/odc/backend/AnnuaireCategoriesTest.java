package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.jayway.jsonpath.JsonPath;
import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.MembreGroupeDepot;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.MembreGroupe;
import com.odc.backend.entite.RoleGroupe;
import com.odc.backend.entite.Utilisateur;

/** Annuaire du lot 11 : catégories, compteurs, tri par activité, rôle affiché et promotions. */
class AnnuaireCategoriesTest extends BaseMessagerieTest {

    @Autowired
    private GroupeDepot groupeDepot;
    @Autowired
    private MembreGroupeDepot membreGroupeDepot;

    private Formation web;
    private Utilisateur referente;
    private Utilisateur moderateur;
    private Utilisateur membre;
    private Utilisateur chef;

    private Groupe groupe(String intitule) {
        return groupeDepot.saveAndFlush(new Groupe(web, intitule, null, LocalDateTime.now()));
    }

    private void role(Groupe groupe, Utilisateur utilisateur, RoleGroupe role) {
        membreGroupeDepot.saveAndFlush(new MembreGroupe(groupe, utilisateur, role, LocalDateTime.now()));
    }

    /** Une formation et ses quatre personnes : référente (aussi intervenante ailleurs), modérateur, membre, admin. */
    private void preparer() {
        web = formation("Web annuaire L11");
        Groupe a = groupe("Full Stack 2026 L11");
        Groupe b = groupe("Full Stack 2025 L11");
        referente = participant("Referente");
        moderateur = participant("Moderateur");
        membre = participant("Membre");
        chef = admin("Chef");
        for (Utilisateur u : List.of(referente, moderateur, membre)) {
            formationValidee(u, web);
        }
        role(a, referente, RoleGroupe.INTERVENANT);
        role(b, referente, RoleGroupe.FORMATEUR_REFERENT);
        role(a, moderateur, RoleGroupe.MODERATEUR);
        role(b, membre, RoleGroupe.MEMBRE);
        role(a, chef, RoleGroupe.MEMBRE);
    }

    private String lister(Utilisateur moi, String... parametres) throws Exception {
        var requete = get("/membres").param("size", "100").with(connecte(moi));
        for (int i = 0; i < parametres.length; i += 2) {
            requete.param(parametres[i], parametres[i + 1]);
        }
        return mockMvc.perform(requete).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private Map<String, Object> compteurs(Utilisateur moi, Long formation) throws Exception {
        var requete = get("/membres/compteurs").with(connecte(moi));
        if (formation != null) {
            requete.param("formation", formation.toString());
        }
        return JsonPath.read(mockMvc.perform(requete).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString(), "$");
    }

    private static long n(Map<String, Object> compteurs, String champ) {
        return ((Number) compteurs.get(champ)).longValue();
    }

    @Test
    void leRoleAfficheEstLePlusHautRoleEtLesPromotionsSontTousSesGroupes() throws Exception {
        preparer();
        String json = lister(membre, "formation", web.getId().toString());
        assertThat(JsonPath.<List<String>>read(json, "$.content[?(@.prenom == 'Referente')].roleAffiche"))
                .containsExactly("FORMATEUR_REFERENT");
        assertThat(JsonPath.<List<String>>read(json, "$.content[?(@.prenom == 'Referente')].libelleRole"))
                .containsExactly("Formateur référent");
        assertThat(JsonPath.<List<List<String>>>read(json, "$.content[?(@.prenom == 'Referente')].promotions"))
                .containsExactly(List.of("Full Stack 2025 L11", "Full Stack 2026 L11"));
        assertThat(JsonPath.<List<String>>read(json, "$.content[?(@.prenom == 'Moderateur')].libelleRole"))
                .containsExactly("Modérateur");
        assertThat(JsonPath.<List<String>>read(json, "$.content[?(@.prenom == 'Membre')].libelleRole"))
                .containsExactly("Participant");
        String admins = lister(membre, "categorie", "ADMINISTRATEURS", "nom", "Admin");
        assertThat(JsonPath.<List<String>>read(admins, "$.content[?(@.prenom == 'Chef')].libelleRole"))
                .containsExactly("Administrateur");
        assertThat(JsonPath.<List<Object>>read(json, "$.content[*].email")).isEmpty();
    }

    @Test
    void chaquePersonneEstDansUneSeuleCategorieEtLesCompteursSuiventLaMemeBaseQueLaListe() throws Exception {
        preparer();
        String id = web.getId().toString();
        assertThat(JsonPath.<List<String>>read(lister(membre, "formation", id, "categorie", "MODERATEURS"),
                "$.content[*].prenom")).containsExactlyInAnyOrder("Referente", "Moderateur");
        assertThat(JsonPath.<List<String>>read(lister(membre, "formation", id, "categorie", "MEMBRES"),
                "$.content[*].prenom")).containsExactly("Membre");
        assertThat(JsonPath.<List<String>>read(lister(membre, "formation", id, "categorie", "ADMINISTRATEURS"),
                "$.content[*].prenom")).isEmpty(); // le filtre formation ne garde que les participants, comme avant

        Map<String, Object> formation = compteurs(membre, web.getId());
        assertThat(n(formation, "tous")).isEqualTo(3);
        assertThat(n(formation, "membres")).isEqualTo(1);
        assertThat(n(formation, "moderateurs")).isEqualTo(2);
        assertThat(n(formation, "administrateurs")).isZero();
        assertThat(n(formation, "tous")).isEqualTo(((Number) JsonPath.read(lister(membre, "formation", id),
                "$.totalElements")).longValue());

        Map<String, Object> tout = compteurs(membre, null);
        assertThat(n(tout, "membres") + n(tout, "moderateurs") + n(tout, "administrateurs")).isEqualTo(n(tout, "tous"));
        assertThat(n(tout, "tous")).isEqualTo(((Number) JsonPath.read(lister(membre), "$.totalElements")).longValue());
        for (String categorie : List.of("MEMBRES", "MODERATEURS", "ADMINISTRATEURS")) {
            assertThat(((Number) JsonPath.read(lister(membre, "categorie", categorie), "$.totalElements")).longValue())
                    .isEqualTo(n(tout, categorie.toLowerCase()));
        }
        assertThat(n(tout, "enLigne")).isEqualTo(((Number) JsonPath.read(lister(membre, "enLigne", "true"),
                "$.totalElements")).longValue());
    }

    @Test
    void leTriParActiviteEstStableEtNeRenvoieJamaisLaDate() throws Exception {
        preparer();
        Utilisateur jamais = participant("Jamais");
        formationValidee(jamais, web);
        LocalDateTime maintenant = LocalDateTime.now();
        jdbc.update("UPDATE utilisateur SET derniere_activite = ? WHERE id = ?", maintenant.minusHours(5), referente.getId());
        jdbc.update("UPDATE utilisateur SET derniere_activite = ? WHERE id = ?", maintenant.minusHours(1), moderateur.getId());
        jdbc.update("UPDATE utilisateur SET derniere_activite = ? WHERE id = ?", maintenant.minusHours(1), membre.getId());
        jdbc.update("UPDATE utilisateur SET derniere_activite = NULL WHERE id = ?", jamais.getId());
        synchroniser(); // relit les comptes modifiés par SQL

        String json = lister(chef, "formation", web.getId().toString(), "tri", "ACTIVITE");
        // Membre et Moderateur ont la même activité : départage par nom (identique), puis prénom.
        assertThat(JsonPath.<List<String>>read(json, "$.content[*].prenom"))
                .containsExactly("Membre", "Moderateur", "Referente", "Jamais");
        assertThat(json).doesNotContain("derniereActivite");
        assertThat(JsonPath.<String>read(json, "$.content[0].inactifDepuis.unite")).isEqualTo("HEURES");
        assertThat(JsonPath.<List<String>>read(lister(chef, "formation", web.getId().toString(), "tri", "NOM"),
                "$.content[*].prenom")).containsExactly("Jamais", "Membre", "Moderateur", "Referente");
    }

    @Test
    void lesParametresInconnusSontRefusesEtUneConnexionEstExigee() throws Exception {
        Utilisateur awa = participant("Awa");
        mockMvc.perform(get("/membres").param("categorie", "INCONNUE").with(connecte(awa)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/membres").param("tri", "AGE").with(connecte(awa))).andExpect(status().isBadRequest());
        mockMvc.perform(get("/membres/compteurs")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/membres/compteurs").with(connecte(awa))).andExpect(status().isOk())
                .andExpect(jsonPath("$.tous").isNumber());
    }
}
