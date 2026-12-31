package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.FavoriDepot;
import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.JetonDepot;
import com.odc.backend.depot.OffreDepot;
import com.odc.backend.depot.ParametresNotificationDepot;
import com.odc.backend.depot.ParcoursDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Favori;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Jeton;
import com.odc.backend.entite.Offre;
import com.odc.backend.entite.ParametresNotification;
import com.odc.backend.entite.Parcours;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.StatutOffre;
import com.odc.backend.entite.StatutParcours;
import com.odc.backend.entite.TypeJeton;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.service.ServiceEmail;
import com.odc.backend.service.ServiceMaintenance;
import com.odc.backend.service.ServiceNotification;

/** Rappels, expiration et nettoyage (section 3.6), sur une vraie base. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
@AncienComportement // lot 13 : groupes de messagerie et e-mails d'offres activés
class TachesPlanifieesTest {

    @Autowired
    private ServiceNotification serviceNotification;
    @Autowired
    private ServiceMaintenance serviceMaintenance;
    @Autowired
    private UtilisateurDepot utilisateurDepot;
    @Autowired
    private FormationDepot formationDepot;
    @Autowired
    private ParcoursDepot parcoursDepot;
    @Autowired
    private OffreDepot offreDepot;
    @Autowired
    private FavoriDepot favoriDepot;
    @Autowired
    private ParametresNotificationDepot parametresDepot;
    @Autowired
    private JetonDepot jetonDepot;

    @MockitoBean
    private ServiceEmail serviceEmail;

    @Test
    void rappelPourSaFormationEtPourSesFavoris() {
        Formation web = formationDepot.save(new Formation("Formation test web"));
        Formation data = formationDepot.save(new Formation("Formation test data"));
        Utilisateur awa = participant("awa", web); // formation ciblée : rappel
        Utilisateur ben = participant("ben", data); // autre formation, mais en favori : rappel
        Utilisateur dia = participant("dia", web); // rappels coupés : rien
        ParametresNotification parametres = new ParametresNotification(dia);
        parametres.setRappelsActifs(false);
        parametresDepot.saveAndFlush(parametres);
        Offre proche = offre("Offre proche", web, LocalDateTime.now().plusHours(10));
        Offre loin = offre("Offre lointaine", web, LocalDateTime.now().plusHours(30));
        favoriDepot.saveAndFlush(new Favori(ben, proche));

        int envoyes = serviceNotification.envoyerRappels(LocalDateTime.now());

        assertThat(envoyes).isEqualTo(2);
        verify(serviceEmail).envoyerRappel(awa, proche);
        verify(serviceEmail).envoyerRappel(ben, proche);
        verify(serviceEmail, never()).envoyerRappel(dia, proche);
        verify(serviceEmail, never()).envoyerRappel(any(), eq(loin));
    }

    @Test
    void pasDeRappelEnDouble() {
        Formation web = formationDepot.save(new Formation("Formation test web"));
        participant("awa", web);
        offre("Offre proche", web, LocalDateTime.now().plusHours(10));

        serviceNotification.envoyerRappels(LocalDateTime.now());
        int deuxiemePassage = serviceNotification.envoyerRappels(LocalDateTime.now());

        assertThat(deuxiemePassage).isZero();
        verify(serviceEmail, times(1)).envoyerRappel(any(), any());
    }

    @Test
    void expireSeulementLesOffresDepassees() {
        Formation web = formationDepot.save(new Formation("Formation test web"));
        Offre passee = offre("Offre passée", web, LocalDateTime.now().minusHours(1));
        Offre ouverte = offre("Offre ouverte", web, LocalDateTime.now().plusHours(10));

        serviceMaintenance.expirerOffres(LocalDateTime.now());

        assertThat(offreDepot.findById(passee.getId()).orElseThrow().getStatut()).isEqualTo(StatutOffre.EXPIREE);
        assertThat(offreDepot.findById(ouverte.getId()).orElseThrow().getStatut()).isEqualTo(StatutOffre.ACTIVE);
    }

    @Test
    void supprimeLesJetonsUtilisesOuExpires() {
        Formation web = formationDepot.save(new Formation("Formation test web"));
        Utilisateur awa = participant("awa", web);
        jetonDepot.save(new Jeton(awa, TypeJeton.ACTIVATION, "a".repeat(64), LocalDateTime.now().plusDays(1)));
        Jeton utilise = new Jeton(awa, TypeJeton.ACTIVATION, "b".repeat(64), LocalDateTime.now().plusDays(1));
        utilise.setUtilise(true);
        jetonDepot.save(utilise);
        jetonDepot.saveAndFlush(new Jeton(awa, TypeJeton.REINITIALISATION, "c".repeat(64),
                LocalDateTime.now().minusHours(1)));

        serviceMaintenance.nettoyerJetons(LocalDateTime.now());

        assertThat(jetonDepot.findAll()).extracting(Jeton::getValeurHachee).containsExactly("a".repeat(64));
    }

    /** Participant actif avec une période validée dans la formation. */
    private Utilisateur participant(String prenom, Formation formation) {
        Utilisateur participant = utilisateurDepot.save(new Utilisateur("Test", prenom, prenom + "@exemple.com",
                Role.PARTICIPANT, StatutCompte.ACTIF));
        Parcours parcours = new Parcours(participant, formation);
        parcours.ajouterPeriode(StatutParcours.TERMINEE, null, null, false).valider();
        parcoursDepot.saveAndFlush(parcours);
        return participant;
    }

    /** Offre active qui cible la formation, avec sa date limite. */
    private Offre offre(String titre, Formation formation, LocalDateTime dateLimite) {
        Utilisateur admin = utilisateurDepot.findByEmailIgnoreCase("admin@exemple.com")
                .orElseGet(() -> utilisateurDepot.save(new Utilisateur("Test", "admin", "admin@exemple.com",
                        Role.ADMIN, StatutCompte.ACTIF)));
        Offre offre = new Offre(titre, "Orange", "STAGE", "Description", "Java", "rh@exemple.com", admin);
        offre.setDateLimite(dateLimite);
        offre.getFormations().add(formation);
        return offreDepot.saveAndFlush(offre);
    }
}