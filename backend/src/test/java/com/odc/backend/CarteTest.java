package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.MembreGroupeDepot;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.MembreGroupe;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.RoleGroupe;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;

/**
 * Lot 12 : carte des membres. Réglages (activé, niveau), arrondi de la position,
 * zone selon le niveau, filtres de GET /positions, « Près de vous » et « Ma zone ».
 */
@ExtendWith(OutputCaptureExtension.class)
class CarteTest extends BaseMessagerieTest {

    // Ouagadougou ; Koudougou (≈ 95 km) ; Bobo-Dioulasso (≈ 330 km) ; Paris.
    private static final double[] OUAGA = { 12.371234, -1.523456 };
    private static final double[] KOUDOUGOU = { 12.25, -2.36 };
    private static final double[] BOBO = { 11.18, -4.29 };
    private static final double[] PARIS = { 48.85, 2.35 };

    @Autowired
    private GroupeDepot groupeDepot;
    @Autowired
    private MembreGroupeDepot membreDepot;

    // ---------------------------------------------------------------- outils

    private Utilisateur membre(String prenom, String ville, String pays) {
        Utilisateur utilisateur = participant(prenom);
        utilisateur.setVille(ville);
        utilisateur.setPays(pays);
        return utilisateurDepot.saveAndFlush(utilisateur);
    }

    private ResultActions reglages(Utilisateur moi, String corps) throws Exception {
        return mockMvc.perform(patch("/positions/reglages").with(connecte(moi))
                .contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    private ResultActions placer(Utilisateur moi, double[] point) throws Exception {
        return mockMvc.perform(post("/positions/moi/coordonnees").with(connecte(moi))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"latitude\":" + point[0] + ",\"longitude\":" + point[1] + ",\"precisionMetres\":8}"));
    }

    /** Active le partage (TOUS), au niveau donné, et envoie une position. */
    private void partager(Utilisateur moi, String niveau, double[] point) throws Exception {
        reglages(moi, "{\"active\":true,\"niveau\":\"" + niveau + "\"}").andExpect(status().isOk());
        placer(moi, point).andExpect(status().isOk());
    }

    private ResultActions carte(Utilisateur moi, String parametres) throws Exception {
        return mockMvc.perform(get("/positions" + parametres).with(connecte(moi))).andExpect(status().isOk());
    }

    private Map<String, Object> ligneEnBase(Utilisateur utilisateur) {
        synchroniser();
        return jdbc.queryForMap("SELECT latitude, longitude, precision_metres FROM partage_position"
                + " WHERE utilisateur_id = ?", utilisateur.getId());
    }

    // ---------------------------------------------------------------- réglages

    @Test
    void parDefautLePartageEstDesactiveAuNiveauVille() throws Exception {
        Utilisateur awa = membre("Awa", "Ouagadougou", "Burkina Faso");

        mockMvc.perform(get("/positions/reglages").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.niveau").value("VILLE"))
                .andExpect(jsonPath("$.visibilite").doesNotExist())
                .andExpect(jsonPath("$.destinataires.length()").value(0))
                .andExpect(jsonPath("$.ceQueVoientLesAutres.niveau").value("VILLE"))
                .andExpect(jsonPath("$.ceQueVoientLesAutres.zone").value("Ouagadougou, Burkina Faso"));
        mockMvc.perform(get("/positions/moi").with(connecte(awa)))
                .andExpect(jsonPath("$.actif").value(false))
                .andExpect(jsonPath("$.niveau").value("VILLE"));
        placer(awa, OUAGA).andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM partage_position WHERE utilisateur_id = ?",
                Integer.class, awa.getId())).isZero();
    }

    @Test
    void activerPuisDesactiverEffaceLaPositionMaisGardeLeNiveau() throws Exception {
        Utilisateur awa = participant("Awa");

        reglages(awa, "{\"active\":true}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.visibilite").value("TOUS"));
        placer(awa, OUAGA).andExpect(status().isOk());
        reglages(awa, "{\"niveau\":\"PAYS\"}").andExpect(jsonPath("$.niveau").value("PAYS"));

        reglages(awa, "{\"active\":false}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.niveau").value("PAYS"));
        synchroniser();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM partage_position WHERE utilisateur_id = ?",
                Integer.class, awa.getId())).isZero();
        assertThat(jdbc.queryForObject("SELECT niveau_position FROM utilisateur WHERE id = ?", String.class,
                awa.getId())).isEqualTo("PAYS");
        placer(awa, OUAGA).andExpect(status().isConflict());
    }

    @Test
    void lesReglagesControlentVisibiliteEtDestinataires() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");

        reglages(awa, "{\"visibilite\":\"CONTACTS\"}")
                .andExpect(status().isConflict());
        reglages(awa, "{\"active\":false,\"visibilite\":\"TOUS\"}").andExpect(status().isBadRequest());
        reglages(awa, "{\"active\":true,\"visibilite\":\"CHOISIS\"}").andExpect(status().isBadRequest());
        reglages(awa, "{\"active\":true,\"visibilite\":\"CHOISIS\",\"destinataires\":[" + ben.getId() + "]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.visibilite").value("CHOISIS"))
                .andExpect(jsonPath("$.destinataires[0].id").value(ben.getId()))
                .andExpect(jsonPath("$.destinataires[0].email").doesNotExist());
        reglages(awa, "{\"visibilite\":\"CONTACTS\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.visibilite").value("CONTACTS"))
                .andExpect(jsonPath("$.destinataires.length()").value(0));
        reglages(awa, "{\"niveau\":\"INCONNU\"}").andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------------- arrondi

    @Test
    void laPositionEstArrondieAuNiveauEtJamaisGardeeExacte(CapturedOutput journaux) throws Exception {
        // Seulement ce qui est écrit pendant ce test (la capture garde aussi les tests précédents).
        int debut = journaux.getAll().length();
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");

        partager(awa, "QUARTIER", OUAGA);
        assertThat(ligneEnBase(awa)).containsEntry("latitude", 12.37).containsEntry("longitude", -1.52)
                .containsEntry("precision_metres", null);

        reglages(awa, "{\"niveau\":\"VILLE\"}");
        placer(awa, OUAGA).andExpect(jsonPath("$.latitude").value(12.4)).andExpect(jsonPath("$.longitude").value(-1.5));
        reglages(awa, "{\"niveau\":\"PAYS\"}");
        placer(awa, OUAGA);
        assertThat(ligneEnBase(awa)).containsEntry("latitude", 12.0).containsEntry("longitude", -2.0);
        reglages(awa, "{\"niveau\":\"CONTINENT\"}");
        placer(awa, OUAGA);
        assertThat(ligneEnBase(awa)).containsEntry("latitude", 10.0).containsEntry("longitude", 0.0);
        carte(ben, "").andExpect(jsonPath("$.content[0].latitude").value(10.0))
                .andExpect(jsonPath("$.content[0].niveau").value("CONTINENT"));

        assertThat(journaux.getAll().substring(debut)).doesNotContain("12.371234").doesNotContain("-1.523456")
                .doesNotContain("12.37123").doesNotContain("1.52345");
    }

    @Test
    void changerDeNiveauReArronditOuEffaceLaPosition() throws Exception {
        Utilisateur awa = participant("Awa");
        Utilisateur ben = participant("Ben");
        partager(awa, "QUARTIER", OUAGA);

        // Moins précis : le point enregistré est ré-arrondi tout de suite.
        reglages(awa, "{\"niveau\":\"PAYS\"}").andExpect(status().isOk());
        assertThat(ligneEnBase(awa)).containsEntry("latitude", 12.0).containsEntry("longitude", -2.0);

        // Plus précis : le point est effacé jusqu'au prochain envoi ; le partage reste actif.
        reglages(awa, "{\"niveau\":\"VILLE\"}").andExpect(jsonPath("$.active").value(true));
        assertThat(ligneEnBase(awa)).containsEntry("latitude", null).containsEntry("longitude", null);
        carte(ben, "").andExpect(jsonPath("$.totalElements").value(0));

        placer(awa, OUAGA);
        carte(ben, "").andExpect(jsonPath("$.content[0].latitude").value(12.4));
    }

    // ---------------------------------------------------------------- zone selon le niveau

    @Test
    void laZoneDependDuNiveauPartout() throws Exception {
        Utilisateur awa = membre("Awa", "Ouagadougou", "Burkina Faso");
        Utilisateur ben = membre("Ben", "Ouagadougou", "Burkina Faso");
        partager(awa, "VILLE", OUAGA);
        partager(ben, "VILLE", OUAGA);

        carte(ben, "").andExpect(jsonPath("$.content[0].zone").value("Ouagadougou, Burkina Faso"));
        mockMvc.perform(get("/positions/pres-de-moi").with(connecte(ben)))
                .andExpect(jsonPath("$[0].zone").value("Ouagadougou, Burkina Faso"));
        mockMvc.perform(get("/positions/ma-zone").with(connecte(awa)))
                .andExpect(jsonPath("$.zone").value("Ouagadougou, Burkina Faso"));

        // Niveau PAYS : jamais la ville du profil, nulle part.
        reglages(awa, "{\"niveau\":\"PAYS\"}")
                .andExpect(jsonPath("$.ceQueVoientLesAutres.zone").value("Burkina Faso"));
        placer(awa, OUAGA);
        String carte = carte(ben, "").andExpect(jsonPath("$.content[0].zone").value("Burkina Faso"))
                .andReturn().getResponse().getContentAsString();
        String proches = mockMvc.perform(get("/positions/pres-de-moi").with(connecte(ben)))
                .andExpect(jsonPath("$[0].zone").value("Burkina Faso"))
                .andExpect(jsonPath("$[0].proximite").value("MEME_PAYS"))
                .andReturn().getResponse().getContentAsString();
        mockMvc.perform(get("/positions/ma-zone").with(connecte(awa)))
                .andExpect(jsonPath("$.zone").value("Burkina Faso"));
        assertThat(carte).doesNotContain("Ouagadougou");
        assertThat(proches).doesNotContain("Ouagadougou");

        // Niveau CONTINENT : le continent, d'après le point arrondi.
        reglages(awa, "{\"niveau\":\"CONTINENT\"}");
        placer(awa, OUAGA);
        String continent = carte(ben, "").andExpect(jsonPath("$.content[0].zone").value("Afrique"))
                .andReturn().getResponse().getContentAsString();
        assertThat(continent).doesNotContain("Ouagadougou").doesNotContain("Burkina");
        mockMvc.perform(get("/positions/reglages").with(connecte(awa)))
                .andExpect(jsonPath("$.ceQueVoientLesAutres.zone").value("Afrique"));
        mockMvc.perform(get("/positions/ma-zone").with(connecte(awa)))
                .andExpect(jsonPath("$.zone").value("Afrique"))
                .andExpect(jsonPath("$.nombre").value(1));
    }

    // ---------------------------------------------------------------- filtres

    @Test
    void lesFiltresDeLaCarte() throws Exception {
        Formation formation = formation("Formation carte");
        Utilisateur moi = membre("Moi", "Ouagadougou", "Burkina Faso");
        Utilisateur camarade = membre("Camarade", "Bobo-Dioulasso", "Burkina Faso");
        Utilisateur voisin = membre("Voisin", "ouagadougou ", "burkina faso");
        Utilisateur discret = membre("Discret", "Ouagadougou", "Burkina Faso");
        Utilisateur lointain = membre("Lointain", "Paris", "France");
        formationValidee(moi, formation);
        formationValidee(camarade, formation);
        partager(camarade, "VILLE", BOBO);
        partager(voisin, "VILLE", OUAGA);
        partager(discret, "PAYS", OUAGA);
        partager(lointain, "VILLE", PARIS);
        synchroniser();
        // Chaque requête note l'activité : on fixe celle de chacun.
        jdbc.update("UPDATE utilisateur SET derniere_activite = NULL WHERE id IN (?, ?, ?)", moi.getId(),
                discret.getId(), lointain.getId());
        jdbc.update("UPDATE utilisateur SET derniere_activite = ? WHERE id = ?", LocalDateTime.now(),
                camarade.getId());
        jdbc.update("UPDATE utilisateur SET derniere_activite = ? WHERE id = ?", LocalDateTime.now().minusHours(1),
                voisin.getId());

        carte(moi, "").andExpect(jsonPath("$.totalElements").value(4));
        carte(moi, "?filtre=EN_LIGNE").andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(camarade.getId()))
                .andExpect(jsonPath("$.content[0].enLigne").value(true));
        carte(moi, "?filtre=MA_FORMATION").andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(camarade.getId()));
        // « Ma ville » ne montre pas Discret, qui ne montre que son pays (niveau PAYS).
        carte(moi, "?filtre=MA_VILLE").andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(voisin.getId()));
        mockMvc.perform(get("/positions?filtre=MAUVAIS").with(connecte(moi))).andExpect(status().isBadRequest());

        // Sans ville dans mon profil, « Ma ville » est vide.
        carte(participant("SansVille"), "?filtre=MA_VILLE").andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void leFiltreParGroupeEtSesDroits() throws Exception {
        Utilisateur moi = participant("Moi");
        Utilisateur collegue = participant("Collegue");
        Utilisateur autre = participant("Autre");
        Utilisateur chef = admin("Chef");
        Groupe groupe = groupeDepot.saveAndFlush(new Groupe(formation("Formation groupe carte"), "Groupe carte",
                null, LocalDateTime.now()));
        membreDepot.saveAndFlush(new MembreGroupe(groupe, moi, RoleGroupe.MEMBRE, LocalDateTime.now()));
        membreDepot.saveAndFlush(new MembreGroupe(groupe, collegue, RoleGroupe.MEMBRE, LocalDateTime.now()));
        partager(collegue, "VILLE", OUAGA);
        partager(autre, "VILLE", OUAGA);
        synchroniser();
        jdbc.update("UPDATE utilisateur SET derniere_activite = NULL WHERE id = ?", collegue.getId());

        carte(moi, "?groupe=" + groupe.getId()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(collegue.getId()));
        carte(chef, "?groupe=" + groupe.getId()).andExpect(jsonPath("$.totalElements").value(1));
        mockMvc.perform(get("/positions?groupe=" + groupe.getId()).with(connecte(autre)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/positions?groupe=999999").with(connecte(chef))).andExpect(status().isNotFound());
        carte(moi, "?groupe=" + groupe.getId() + "&filtre=EN_LIGNE").andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void seulsLesComptesActifsEtAutorisesApparaissent() throws Exception {
        Utilisateur moi = participant("Moi");
        Utilisateur suspendu = participant("Suspendu");
        Utilisateur contactsSeulement = participant("Contacts");
        partager(suspendu, "VILLE", OUAGA);
        reglages(contactsSeulement, "{\"active\":true,\"visibilite\":\"CONTACTS\"}");
        placer(contactsSeulement, OUAGA);
        synchroniser();
        jdbc.update("UPDATE utilisateur SET statut = 'SUSPENDU_INACTIF' WHERE id = ?", suspendu.getId());

        String json = carte(moi, "").andExpect(jsonPath("$.totalElements").value(0))
                .andReturn().getResponse().getContentAsString();
        assertThat(json).doesNotContain("@exemple.com");
        mockMvc.perform(get("/positions/pres-de-moi").with(connecte(moi))).andExpect(jsonPath("$.length()").value(0));
    }

    // ---------------------------------------------------------------- près de vous, ma zone

    @Test
    void presDeMoiRangeParProximiteSansDonnerLaDistance() throws Exception {
        Utilisateur moi = membre("Moi", "Ouagadougou", "Burkina Faso");
        Utilisateur memeVille = membre("MemeVille", "Ouagadougou", "Burkina Faso");
        Utilisateur region = membre("Region", null, null);
        Utilisateur pays = membre("Pays", "Bobo-Dioulasso", "Burkina Faso");
        Utilisateur paysSeulement = membre("PaysSeulement", "Ouagadougou", "Burkina Faso");
        Utilisateur loin = membre("Loin", "Paris", "France");
        partager(moi, "VILLE", OUAGA);
        partager(memeVille, "QUARTIER", BOBO); // même ville d'après le profil
        partager(region, "VILLE", KOUDOUGOU); // ≈ 95 km, sans profil
        partager(pays, "VILLE", BOBO);
        partager(paysSeulement, "PAYS", OUAGA); // niveau PAYS : la ville et la distance ne comptent pas
        partager(loin, "VILLE", PARIS);

        String json = mockMvc.perform(get("/positions/pres-de-moi?limite=10").with(connecte(moi)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].id").value(memeVille.getId()))
                .andExpect(jsonPath("$[0].proximite").value("MEME_VILLE"))
                .andExpect(jsonPath("$[1].id").value(region.getId()))
                .andExpect(jsonPath("$[1].proximite").value("MEME_REGION"))
                .andExpect(jsonPath("$[2].proximite").value("MEME_PAYS"))
                .andExpect(jsonPath("$[3].proximite").value("MEME_PAYS"))
                .andExpect(jsonPath("$[2:4].id", containsInAnyOrder(pays.getId().intValue(),
                        paysSeulement.getId().intValue())))
                .andReturn().getResponse().getContentAsString();
        assertThat(json).doesNotContain("distance").doesNotContain("latitude").doesNotContain("@exemple.com");

        mockMvc.perform(get("/positions/pres-de-moi?limite=1").with(connecte(moi)))
                .andExpect(jsonPath("$.length()").value(1));
        mockMvc.perform(get("/positions/pres-de-moi?limite=0").with(connecte(moi))).andExpect(status().isBadRequest());
        mockMvc.perform(get("/positions/pres-de-moi?limite=21").with(connecte(moi))).andExpect(status().isBadRequest());

        // Ma zone : les membres que je vois dans ma ville (MEME_VILLE).
        mockMvc.perform(get("/positions/ma-zone").with(connecte(moi)))
                .andExpect(jsonPath("$.zone").value("Ouagadougou, Burkina Faso"))
                .andExpect(jsonPath("$.nombre").value(1))
                .andExpect(jsonPath("$.partageActif").value(true));
        // Au niveau PAYS : tout le pays (ville, région et pays).
        reglages(moi, "{\"niveau\":\"PAYS\"}");
        mockMvc.perform(get("/positions/ma-zone").with(connecte(moi)))
                .andExpect(jsonPath("$.zone").value("Burkina Faso"))
                .andExpect(jsonPath("$.nombre").value(3));
    }

    @Test
    void maZoneSansProfilNiPartage() throws Exception {
        mockMvc.perform(get("/positions/ma-zone").with(connecte(participant("Inconnu"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.zone").doesNotExist())
                .andExpect(jsonPath("$.nombre").value(0))
                .andExpect(jsonPath("$.partageActif").value(false));
    }

    // ---------------------------------------------------------------- droits

    @Test
    void lesNouvellesRoutesDemandentUnCompteActif() throws Exception {
        Utilisateur suspendu = utilisateur("Sam", "Suspendu", Role.PARTICIPANT, StatutCompte.SUSPENDU_INACTIF);
        for (String adresse : new String[] { "/positions/reglages", "/positions/pres-de-moi", "/positions/ma-zone" }) {
            mockMvc.perform(get(adresse)).andExpect(status().isUnauthorized());
            mockMvc.perform(get(adresse).with(connecte(suspendu))).andExpect(status().isForbidden());
        }
        reglages(suspendu, "{\"active\":true}").andExpect(status().isForbidden());
        mockMvc.perform(patch("/positions/reglages").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        // L'administrateur règle aussi sa propre carte.
        reglages(admin("Chef"), "{\"active\":true,\"niveau\":\"QUARTIER\"}").andExpect(status().isOk());
        // La route de compatibilité reste disponible.
        mockMvc.perform(put("/positions/moi").with(connecte(participant("Compat")))
                .contentType(MediaType.APPLICATION_JSON).content("{\"visibilite\":\"TOUS\",\"duree\":\"UNE_HEURE\"}"))
                .andExpect(status().isOk());
    }
}
