package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.ResultActions;

import com.odc.backend.depot.EvenementDepot;
import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.InscriptionEvenementDepot;
import com.odc.backend.depot.MembreGroupeDepot;
import com.odc.backend.entite.EtapeDeroule;
import com.odc.backend.entite.Evenement;
import com.odc.backend.entite.FormatEvenement;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.InscriptionEvenement;
import com.odc.backend.entite.MembreGroupe;
import com.odc.backend.entite.RoleGroupe;
import com.odc.backend.entite.TypeEvenement;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.service.EvenementSupprime;
import com.odc.backend.service.InscriptionEvenementConfirmee;

/**
 * Événements (V10) : visibilité selon le groupe, vue du mois, « à venir »,
 * inscriptions, lien Visio réservé aux inscrits, gestion par l'administrateur.
 */
@RecordApplicationEvents
class EvenementsTest extends BaseMessagerieTest {

    private static final String VISIO = "https://visio.exemple.com/atelier";

    @Autowired
    private EvenementDepot evenementDepot;
    @Autowired
    private InscriptionEvenementDepot inscriptionDepot;
    @Autowired
    private GroupeDepot groupeDepot;
    @Autowired
    private MembreGroupeDepot membreDepot;
    @Autowired
    private ApplicationEvents evenementsPublies;

    // ------------------------------------------------------------ données

    private final LocalDateTime maintenant = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES);

    private Groupe groupe(String intitule) {
        return groupeDepot.saveAndFlush(new Groupe(formation("Formation " + intitule), intitule, null,
                LocalDateTime.now()));
    }

    private void membre(Groupe groupe, Utilisateur utilisateur, RoleGroupe role) {
        membreDepot.saveAndFlush(new MembreGroupe(groupe, utilisateur, role, LocalDateTime.now()));
    }

    private Evenement evenement(String titre, Utilisateur organisateur, Groupe groupe, LocalDateTime debut,
            LocalDateTime fin, FormatEvenement format, Integer places) {
        Evenement evenement = new Evenement(organisateur, LocalDateTime.now());
        evenement.setTitre(titre);
        evenement.setType(TypeEvenement.ATELIER);
        evenement.setDebut(debut);
        evenement.setFin(fin);
        evenement.setFormat(format);
        evenement.setLieu(format == FormatEvenement.PRESENTIEL ? "ODC Dakar" : null);
        evenement.setLienVisio(format == FormatEvenement.EN_LIGNE ? VISIO : null);
        evenement.setPlaces(places);
        evenement.setGroupe(groupe);
        return evenementDepot.saveAndFlush(evenement);
    }

    private Evenement enLigneDansDeuxJours(String titre, Utilisateur organisateur, Groupe groupe, Integer places) {
        return evenement(titre, organisateur, groupe, maintenant.plusDays(2), maintenant.plusDays(2).plusHours(2),
                FormatEvenement.EN_LIGNE, places);
    }

    private void inscrit(Evenement evenement, Utilisateur utilisateur) {
        inscriptionDepot.saveAndFlush(new InscriptionEvenement(evenement.getId(), utilisateur.getId(),
                LocalDateTime.now()));
    }

    private ResultActions inscrire(Evenement evenement, Utilisateur qui) throws Exception {
        return mockMvc.perform(post("/evenements/{id}/inscription", evenement.getId()).with(connecte(qui)));
    }

    private static String json(String format, String lieu, String lien, String debut, String fin, Long groupeId,
            Integer places) {
        return """
                {"titre":"Atelier Angular","description":"Les signaux","type":"ATELIER",
                 "debut":"%s","fin":"%s","format":"%s","lieu":%s,"lienVisio":%s,
                 "places":%s,"groupeId":%s,
                 "deroule":[{"heure":"14:00","titre":"Accueil","texte":"Café"},{"heure":"14:30","titre":"Atelier"}]}
                """.formatted(debut, fin, format, lieu == null ? "null" : "\"" + lieu + "\"",
                lien == null ? "null" : "\"" + lien + "\"", places, groupeId);
    }

    // ------------------------------------------------------- visibilité

    @Test
    void unParticipantVoitLesEvenementsDeSesGroupesEtDeLaCommunaute() throws Exception {
        Utilisateur administrateur = admin("Admin");
        Utilisateur awa = participant("Awa");
        Groupe sien = groupe("Full Stack EV");
        Groupe autre = groupe("Data EV");
        membre(sien, awa, RoleGroupe.MEMBRE);
        Evenement communaute = enLigneDansDeuxJours("Communauté EV", administrateur, null, null);
        Evenement deSonGroupe = enLigneDansDeuxJours("Son groupe EV", administrateur, sien, null);
        Evenement dAutreGroupe = enLigneDansDeuxJours("Autre groupe EV", administrateur, autre, null);

        mockMvc.perform(get("/evenements/a-venir").param("limite", "20").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + communaute.getId() + ")].groupe").value((Object) null))
                .andExpect(jsonPath("$[?(@.id == " + deSonGroupe.getId() + ")].groupe.intitule").value("Full Stack EV"))
                .andExpect(jsonPath("$[?(@.id == " + dAutreGroupe.getId() + ")]").isEmpty());
        mockMvc.perform(get("/evenements/{id}", dAutreGroupe.getId()).with(connecte(awa)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Événement introuvable."));
        inscrire(dAutreGroupe, awa).andExpect(status().isNotFound());
        mockMvc.perform(get("/evenements/a-venir").param("groupe", autre.getId().toString()).with(connecte(awa)))
                .andExpect(status().isNotFound());
        // L'administrateur voit tout
        mockMvc.perform(get("/evenements/{id}", dAutreGroupe.getId()).with(connecte(administrateur)))
                .andExpect(status().isOk());
    }

    // ------------------------------------------------------- mois, à venir

    @Test
    void laVueDuMoisDonneLesEvenementsQuiTouchentLeMois() throws Exception {
        Utilisateur administrateur = admin("Admin");
        Utilisateur awa = participant("Awa");
        Evenement janvier = evenement("Janvier EV", administrateur, null, LocalDateTime.of(2027, 1, 12, 14, 0),
                LocalDateTime.of(2027, 1, 12, 17, 0), FormatEvenement.PRESENTIEL, null);
        Evenement aCheval = evenement("À cheval EV", administrateur, null, LocalDateTime.of(2027, 1, 31, 20, 0),
                LocalDateTime.of(2027, 2, 1, 10, 0), FormatEvenement.PRESENTIEL, null);
        Evenement fevrier = evenement("Février EV", administrateur, null, LocalDateTime.of(2027, 2, 3, 9, 0),
                LocalDateTime.of(2027, 2, 3, 12, 0), FormatEvenement.PRESENTIEL, null);

        mockMvc.perform(get("/evenements").param("mois", "2027-01").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.titre =~ /.*EV/)].id").value(
                        org.hamcrest.Matchers.contains(janvier.getId().intValue(), aCheval.getId().intValue())));
        mockMvc.perform(get("/evenements").param("mois", "2027-02").with(connecte(awa)))
                .andExpect(jsonPath("$[?(@.titre =~ /.*EV/)].id").value(
                        org.hamcrest.Matchers.contains(aCheval.getId().intValue(), fevrier.getId().intValue())));
        mockMvc.perform(get("/evenements").param("mois", "janvier").with(connecte(awa)))
                .andExpect(status().isBadRequest());
        // Sans paramètre : le mois en cours
        mockMvc.perform(get("/evenements").with(connecte(awa))).andExpect(status().isOk());
    }

    @Test
    void aVenirDonneLesProchainsLeEnCoursCompris() throws Exception {
        Utilisateur administrateur = admin("Admin");
        Utilisateur awa = participant("Awa");
        Evenement fini = evenement("Fini EV", administrateur, null, maintenant.minusHours(5),
                maintenant.minusHours(3), FormatEvenement.PRESENTIEL, null);
        Evenement enCours = evenement("En cours EV", administrateur, null, maintenant.minusHours(1),
                maintenant.plusHours(1), FormatEvenement.PRESENTIEL, null);
        Evenement demain = evenement("Demain EV", administrateur, null, maintenant.plusDays(1),
                maintenant.plusDays(1).plusHours(2), FormatEvenement.PRESENTIEL, null);
        evenement("Dans un mois EV", administrateur, null, maintenant.plusDays(30),
                maintenant.plusDays(30).plusHours(2), FormatEvenement.PRESENTIEL, null);

        mockMvc.perform(get("/evenements/a-venir").param("limite", "2").with(connecte(awa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(enCours.getId()))
                .andExpect(jsonPath("$[0].enCours").value(true))
                .andExpect(jsonPath("$[0].inscriptionOuverte").value(false))
                .andExpect(jsonPath("$[1].id").value(demain.getId()))
                .andExpect(jsonPath("$[1].enCours").value(false))
                .andExpect(jsonPath("$[1].inscriptionOuverte").value(true));
        mockMvc.perform(get("/evenements/a-venir").param("limite", "20").with(connecte(awa)))
                .andExpect(jsonPath("$[?(@.id == " + fini.getId() + ")]").isEmpty());
        mockMvc.perform(get("/evenements/a-venir").param("limite", "21").with(connecte(awa)))
                .andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------- inscription

    @Test
    void lInscriptionDonneLeLienVisioCacheAuxAutres() throws Exception {
        Utilisateur administrateur = admin("Admin");
        Utilisateur awa = participant("Awa");
        Utilisateur moussa = participant("Moussa");
        Evenement atelier = enLigneDansDeuxJours("Atelier EV", administrateur, null, 10);

        mockMvc.perform(get("/evenements/{id}", atelier.getId()).with(connecte(moussa)))
                .andExpect(jsonPath("$.lienVisio").value((Object) null))
                .andExpect(jsonPath("$.lienVisioDisponibleApresInscription").value(true))
                .andExpect(jsonPath("$.inscrit").value(false));
        inscrire(atelier, awa)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.inscrit").value(true))
                .andExpect(jsonPath("$.lienVisio").value(VISIO))
                .andExpect(jsonPath("$.lienVisioDisponibleApresInscription").value(false))
                .andExpect(jsonPath("$.nombreInscrits").value(1))
                .andExpect(jsonPath("$.placesRestantes").value(9));
        assertThat(evenementsPublies.stream(InscriptionEvenementConfirmee.class))
                .containsExactly(new InscriptionEvenementConfirmee(atelier.getId(), awa.getId()));

        // L'autre participant ne voit toujours pas le lien, l'administrateur si
        mockMvc.perform(get("/evenements/{id}", atelier.getId()).with(connecte(moussa)))
                .andExpect(jsonPath("$.lienVisio").value((Object) null));
        mockMvc.perform(get("/evenements/{id}", atelier.getId()).with(connecte(administrateur)))
                .andExpect(jsonPath("$.lienVisio").value(VISIO));
    }

    @Test
    void enPresentielLeLienNEstPasAnnonce() throws Exception {
        Utilisateur administrateur = admin("Admin");
        Evenement rencontre = evenement("Rencontre EV", administrateur, null, maintenant.plusDays(3),
                maintenant.plusDays(3).plusHours(2), FormatEvenement.PRESENTIEL, null);

        mockMvc.perform(get("/evenements/{id}", rencontre.getId()).with(connecte(participant("Awa"))))
                .andExpect(jsonPath("$.lieu").value("ODC Dakar"))
                .andExpect(jsonPath("$.placesRestantes").value((Object) null))
                .andExpect(jsonPath("$.lienVisioDisponibleApresInscription").value(false));
    }

    @Test
    void uneSecondeInscriptionNeCreePasDeDoublon() throws Exception {
        Utilisateur awa = participant("Awa");
        Evenement atelier = enLigneDansDeuxJours("Atelier EV", admin("Admin"), null, null);

        inscrire(atelier, awa).andExpect(status().isCreated());
        inscrire(atelier, awa)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombreInscrits").value(1));
        assertThat(inscriptionDepot.countByIdEvenementId(atelier.getId())).isEqualTo(1);
    }

    @Test
    void refuseLInscriptionSiCompletOuDejaCommence() throws Exception {
        Utilisateur administrateur = admin("Admin");
        Utilisateur awa = participant("Awa");
        Evenement complet = enLigneDansDeuxJours("Complet EV", administrateur, null, 1);
        inscrit(complet, participant("Moussa"));
        Evenement commence = evenement("Commencé EV", administrateur, null, maintenant.minusMinutes(10),
                maintenant.plusHours(1), FormatEvenement.EN_LIGNE, null);

        inscrire(complet, awa)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("L'événement est complet."));
        mockMvc.perform(get("/evenements/{id}", complet.getId()).with(connecte(awa)))
                .andExpect(jsonPath("$.complet").value(true))
                .andExpect(jsonPath("$.placesRestantes").value(0))
                .andExpect(jsonPath("$.inscriptionOuverte").value(false));
        inscrire(commence, awa)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("L'événement a déjà commencé : les inscriptions sont fermées."));
    }

    @Test
    void laDesinscriptionEstPossibleAvantLeDebutSeulement() throws Exception {
        Utilisateur administrateur = admin("Admin");
        Utilisateur awa = participant("Awa");
        Evenement atelier = enLigneDansDeuxJours("Atelier EV", administrateur, null, null);
        Evenement commence = evenement("Commencé EV", administrateur, null, maintenant.minusMinutes(10),
                maintenant.plusHours(1), FormatEvenement.EN_LIGNE, null);
        inscrit(atelier, awa);
        inscrit(commence, awa);

        mockMvc.perform(delete("/evenements/{id}/inscription", atelier.getId()).with(connecte(awa)))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/evenements/{id}/inscription", atelier.getId()).with(connecte(awa)))
                .andExpect(status().isNoContent());
        assertThat(inscriptionDepot.countByIdEvenementId(atelier.getId())).isZero();
        mockMvc.perform(delete("/evenements/{id}/inscription", commence.getId()).with(connecte(awa)))
                .andExpect(status().isConflict());
    }

    // -------------------------------------------------------------- gestion

    @Test
    void lAdministrateurCreeModifieEtSupprimeUnEvenement() throws Exception {
        Utilisateur administrateur = admin("Admin");
        Groupe fullStack = groupe("Full Stack EV");
        membre(fullStack, administrateur, RoleGroupe.FORMATEUR_REFERENT);
        String debut = maintenant.plusDays(5).toString();
        String fin = maintenant.plusDays(5).plusHours(3).toString();

        String reponse = mockMvc.perform(post("/evenements").with(connecte(administrateur))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("EN_LIGNE", null, VISIO, debut, fin, fullStack.getId(), 30)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.titre").value("Atelier Angular"))
                .andExpect(jsonPath("$.groupe.intitule").value("Full Stack EV"))
                .andExpect(jsonPath("$.deroule.length()").value(2))
                .andExpect(jsonPath("$.deroule[0].heure").value("14:00"))
                .andExpect(jsonPath("$.deroule[1].titre").value("Atelier"))
                .andExpect(jsonPath("$.organisateur.role").value("ADMIN"))
                .andExpect(jsonPath("$.organisateur.roleGroupe").value("FORMATEUR_REFERENT"))
                .andExpect(jsonPath("$.organisateur.email").doesNotExist())
                .andExpect(jsonPath("$.lienVisio").value(VISIO))
                .andReturn().getResponse().getContentAsString();
        Long id = Long.valueOf(reponse.replaceAll("^\\{\"id\":(\\d+).*$", "$1"));
        inscrit(evenementDepot.findById(id).orElseThrow(), administrateur);
        inscrit(evenementDepot.findById(id).orElseThrow(), participant("Awa"));

        mockMvc.perform(put("/evenements/{id}", id).with(connecte(administrateur))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("PRESENTIEL", "ODC Dakar", null, debut, fin, null, 2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.format").value("PRESENTIEL"))
                .andExpect(jsonPath("$.groupe").value((Object) null))
                .andExpect(jsonPath("$.complet").value(true));
        mockMvc.perform(put("/evenements/{id}", id).with(connecte(administrateur))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("PRESENTIEL", "ODC Dakar", null, debut, fin, null, 1)))
                .andExpect(status().isConflict());

        mockMvc.perform(delete("/evenements/{id}", id).with(connecte(administrateur)))
                .andExpect(status().isNoContent());
        assertThat(evenementDepot.existsById(id)).isFalse();
        assertThat(inscriptionDepot.countByIdEvenementId(id)).isZero();
        List<EvenementSupprime> supprimes = evenementsPublies.stream(EvenementSupprime.class).toList();
        assertThat(supprimes).singleElement().satisfies(e -> assertThat(e.inscritsIds()).hasSize(2));
    }

    @Test
    void laCreationControleLesDatesLeLieuEtLeLien() throws Exception {
        Utilisateur administrateur = admin("Admin");
        String debut = maintenant.plusDays(5).toString();
        String fin = maintenant.plusDays(5).plusHours(3).toString();

        record Cas(String json, int code) {
        }
        List<Cas> cas = List.of(
                new Cas(json("EN_LIGNE", null, VISIO, fin, debut, null, null), 400),
                new Cas(json("EN_LIGNE", null, VISIO, debut, debut, null, null), 400),
                new Cas(json("EN_LIGNE", null, "http://visio.exemple.com", debut, fin, null, null), 400),
                new Cas(json("EN_LIGNE", "ODC Dakar", null, debut, fin, null, null), 400),
                new Cas(json("PRESENTIEL", null, null, debut, fin, null, null), 400),
                new Cas(json("PRESENTIEL", "ODC Dakar", null, debut, fin, null, 0), 400),
                new Cas(json("PRESENTIEL", "ODC Dakar", null, debut, fin, 999_999L, null), 404));
        for (Cas unCas : cas) {
            mockMvc.perform(post("/evenements").with(connecte(administrateur))
                    .contentType(MediaType.APPLICATION_JSON).content(unCas.json()))
                    .andExpect(status().is(unCas.code()));
        }
        mockMvc.perform(post("/evenements").with(connecte(administrateur))
                .contentType(MediaType.APPLICATION_JSON).content(json("PRESENTIEL", "ODC Dakar", null, debut, fin,
                        null, null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.places").value((Object) null));
    }

    @Test
    void seulLAdministrateurGereLesEvenements() throws Exception {
        Utilisateur awa = participant("Awa");
        Evenement atelier = enLigneDansDeuxJours("Atelier EV", admin("Admin"), null, null);
        String debut = maintenant.plusDays(5).toString();
        String fin = maintenant.plusDays(5).plusHours(3).toString();
        String corps = json("PRESENTIEL", "ODC Dakar", null, debut, fin, null, null);

        mockMvc.perform(post("/evenements").with(connecte(awa))
                .contentType(MediaType.APPLICATION_JSON).content(corps))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/evenements/{id}", atelier.getId()).with(connecte(awa))
                .contentType(MediaType.APPLICATION_JSON).content(corps))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/evenements/{id}", atelier.getId()).with(connecte(awa)))
                .andExpect(status().isForbidden());
        assertThat(evenementDepot.existsById(atelier.getId())).isTrue();
    }

    @Test
    void unGroupeQuiADesEvenementsNePeutPasEtreSupprime() throws Exception {
        Utilisateur administrateur = admin("Admin");
        Groupe fullStack = groupe("Full Stack EV");
        enLigneDansDeuxJours("Atelier EV", administrateur, fullStack, null);

        mockMvc.perform(delete("/groupes/{id}", fullStack.getId()).with(connecte(administrateur)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("Impossible de supprimer ce groupe : des événements y sont rattachés."));
        assertThat(groupeDepot.existsById(fullStack.getId())).isTrue();
    }

    @Test
    void leDerouleEstGardeDansLOrdre() {
        Evenement atelier = enLigneDansDeuxJours("Atelier EV", admin("Admin"), null, null);
        atelier.setDeroule(List.of(new EtapeDeroule(null, "Un", null), new EtapeDeroule(null, "Deux", "Texte")));
        evenementDepot.saveAndFlush(atelier);
        synchroniser();

        assertThat(evenementDepot.findById(atelier.getId()).orElseThrow().getDeroule())
                .extracting(EtapeDeroule::getTitre).containsExactly("Un", "Deux");
    }
}
