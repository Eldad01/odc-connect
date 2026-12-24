package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.CandidatureDepot;
import com.odc.backend.depot.OffreDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.CandidatureReponse;
import com.odc.backend.entite.Offre;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.StatutOffre;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RessourceIntrouvableException;
import com.odc.backend.service.ServiceCandidature;

/** Suivi des candidatures (US 11, RG 16), sur une vraie base. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class CandidaturesTest {

    @Autowired
    private ServiceCandidature serviceCandidature;
    @Autowired
    private UtilisateurDepot utilisateurDepot;
    @Autowired
    private OffreDepot offreDepot;
    @Autowired
    private CandidatureDepot candidatureDepot;

    @Test
    void compteLesCandidaturesDUneOffre() {
        Utilisateur awa = utilisateur("awa", Role.PARTICIPANT);
        Utilisateur ben = utilisateur("ben", Role.PARTICIPANT);
        Offre java = offre("Stage Java");
        Offre data = offre("Stage Data");
        serviceCandidature.declarer(awa.getId(), java.getId());
        serviceCandidature.declarer(ben.getId(), java.getId());
        serviceCandidature.declarer(awa.getId(), data.getId());

        assertThat(candidatureDepot.compterParOffre(java.getId())).isEqualTo(2);
        assertThat(candidatureDepot.compterParOffre(data.getId())).isEqualTo(1);
        assertThat(candidatureDepot.compterParOffre(999_999L)).isZero();
    }

    @Test
    void noteEtListeSesCandidaturesAvecLeStatutActuel() {
        Utilisateur awa = utilisateur("awa", Role.PARTICIPANT);
        Offre offre = offre("Stage Java");
        serviceCandidature.declarer(awa.getId(), offre.getId());
        offre.setStatut(StatutOffre.CLOTUREE); // l'offre est clôturée après la candidature
        offreDepot.saveAndFlush(offre);

        assertThat(serviceCandidature.lister(awa.getId(), PageRequest.of(0, 20)).getContent())
                .extracting(CandidatureReponse::titre, CandidatureReponse::statut)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("Stage Java", StatutOffre.CLOTUREE));
    }

    @Test
    void uneSeuleCandidatureParOffre() {
        Utilisateur awa = utilisateur("awa", Role.PARTICIPANT);
        Offre offre = offre("Stage Java");
        serviceCandidature.declarer(awa.getId(), offre.getId());

        assertThatThrownBy(() -> serviceCandidature.declarer(awa.getId(), offre.getId()))
                .isInstanceOf(ConflitException.class);
    }

    @Test
    void annulerUneCandidature() {
        Utilisateur awa = utilisateur("awa", Role.PARTICIPANT);
        Offre offre = offre("Stage Java");
        serviceCandidature.declarer(awa.getId(), offre.getId());

        serviceCandidature.annuler(awa.getId(), offre.getId());

        assertThat(serviceCandidature.lister(awa.getId(), PageRequest.of(0, 20)).getContent()).isEmpty();
    }

    @Test
    void offreInconnue() {
        Utilisateur awa = utilisateur("awa", Role.PARTICIPANT);

        assertThatThrownBy(() -> serviceCandidature.declarer(awa.getId(), 999_999L))
                .isInstanceOf(RessourceIntrouvableException.class);
    }

    @Test
    void lesCandidaturesSontPersonnelles() {
        Utilisateur awa = utilisateur("awa", Role.PARTICIPANT);
        Utilisateur ben = utilisateur("ben", Role.PARTICIPANT);
        serviceCandidature.declarer(awa.getId(), offre("Stage Java").getId());

        assertThat(serviceCandidature.lister(ben.getId(), PageRequest.of(0, 20)).getContent()).isEmpty();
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