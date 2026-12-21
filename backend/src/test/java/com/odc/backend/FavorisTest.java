package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.OffreDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.FavoriReponse;
import com.odc.backend.entite.Offre;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.StatutOffre;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.service.ServiceFavori;

/** Offres favorites (US 08, RG 11), sur une vraie base. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class FavorisTest {

    @Autowired
    private ServiceFavori serviceFavori;
    @Autowired
    private UtilisateurDepot utilisateurDepot;
    @Autowired
    private OffreDepot offreDepot;

    @Test
    void ajouteEtListeSesFavoris() {
        Utilisateur awa = utilisateur("awa", Role.PARTICIPANT);
        serviceFavori.ajouter(awa.getId(), offre("Stage Java").getId());
        serviceFavori.ajouter(awa.getId(), offre("Data analyst").getId());

        assertThat(serviceFavori.lister(awa.getId(), PageRequest.of(0, 20)).getContent())
                .extracting(FavoriReponse::titre)
                .containsExactlyInAnyOrder("Stage Java", "Data analyst");
    }

    @Test
    void refuseUnFavoriEnDouble() {
        Utilisateur awa = utilisateur("awa", Role.PARTICIPANT);
        Offre offre = offre("Stage Java");
        serviceFavori.ajouter(awa.getId(), offre.getId());

        assertThatThrownBy(() -> serviceFavori.ajouter(awa.getId(), offre.getId()))
                .isInstanceOf(ConflitException.class);
    }

    @Test
    void uneOffreExpireeResteAvecLaMentionExpiree() {
        Utilisateur awa = utilisateur("awa", Role.PARTICIPANT);
        Offre offre = offre("Stage Java");
        serviceFavori.ajouter(awa.getId(), offre.getId());
        offre.setDateLimite(LocalDateTime.now().minusHours(1)); // date passée, statut encore ACTIVE
        offreDepot.saveAndFlush(offre);

        assertThat(serviceFavori.lister(awa.getId(), PageRequest.of(0, 20)).getContent())
                .extracting(FavoriReponse::statut)
                .containsExactly(StatutOffre.EXPIREE);
    }

    @Test
    void retireUnFavoriSansErreurMemeDeuxFois() {
        Utilisateur awa = utilisateur("awa", Role.PARTICIPANT);
        Offre offre = offre("Stage Java");
        serviceFavori.ajouter(awa.getId(), offre.getId());

        serviceFavori.retirer(awa.getId(), offre.getId());
        serviceFavori.retirer(awa.getId(), offre.getId());

        assertThat(serviceFavori.lister(awa.getId(), PageRequest.of(0, 20)).getContent()).isEmpty();
    }

    @Test
    void lesFavorisSontPersonnels() {
        Utilisateur awa = utilisateur("awa", Role.PARTICIPANT);
        Utilisateur ben = utilisateur("ben", Role.PARTICIPANT);
        serviceFavori.ajouter(awa.getId(), offre("Stage Java").getId());

        assertThat(serviceFavori.lister(ben.getId(), PageRequest.of(0, 20)).getContent()).isEmpty();
    }

    private Utilisateur utilisateur(String prenom, Role role) {
        return utilisateurDepot.save(new Utilisateur("Test", prenom, prenom + "@exemple.com", role,
                StatutCompte.ACTIF));
    }

    private Offre offre(String titre) {
        Utilisateur admin = utilisateurDepot.findByEmailIgnoreCase("admin@exemple.com")
                .orElseGet(() -> utilisateur("admin", Role.ADMIN));
        return offreDepot.saveAndFlush(new Offre(titre, "Orange", "STAGE", "Description", "Java", "rh@exemple.com",
                admin));
    }
}