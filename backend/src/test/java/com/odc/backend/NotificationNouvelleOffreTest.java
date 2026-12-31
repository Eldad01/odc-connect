package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.NotificationDepot;
import com.odc.backend.depot.OffreDepot;
import com.odc.backend.depot.ParametresNotificationDepot;
import com.odc.backend.depot.ParcoursDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Offre;
import com.odc.backend.entite.ParametresNotification;
import com.odc.backend.entite.Parcours;
import com.odc.backend.entite.PeriodeParcours;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.StatutOffre;
import com.odc.backend.entite.StatutParcours;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.service.ServiceEmail;
import com.odc.backend.service.ServiceNotification;

/**
 * Notification des nouvelles offres (US 05, RG 07, RG 14), sur une vraie base
 * PostgreSQL.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
@AncienComportement // lot 13 : groupes de messagerie et e-mails d'offres activés
class NotificationNouvelleOffreTest {

    @Autowired
    private ServiceNotification serviceNotification;
    @Autowired
    private UtilisateurDepot utilisateurDepot;
    @Autowired
    private FormationDepot formationDepot;
    @Autowired
    private ParcoursDepot parcoursDepot;
    @Autowired
    private OffreDepot offreDepot;
    @Autowired
    private NotificationDepot notificationDepot;
    @Autowired
    private ParametresNotificationDepot parametresDepot;

    @MockitoBean
    private ServiceEmail serviceEmail;

    @Test
    void previentSeulementLesParticipantsConcernes() {
        Formation web = formationDepot.save(new Formation("Formation test web"));
        Formation data = formationDepot.save(new Formation("Formation test data"));
        Utilisateur awa = participant("awa", web, true); // période validée : prévenue
        participant("ben", web, false); // période en attente : non
        participant("fat", data, true); // autre formation : non
        Utilisateur dia = participant("dia", web, true); // notifications coupées : non
        ParametresNotification parametres = new ParametresNotification(dia);
        parametres.setNotificationsActives(false);
        parametresDepot.saveAndFlush(parametres);
        Offre offre = offre(web);

        serviceNotification.notifierNouvelleOffre(offre.getId());

        verify(serviceEmail, times(1)).envoyerNouvelleOffre(any(), any());
        verify(serviceEmail).envoyerNouvelleOffre(awa, offre);
        assertThat(notificationDepot.count()).isEqualTo(1);
    }

    @Test
    void unParticipantSuspenduNeRecoitRien() {
        Formation web = formationDepot.save(new Formation("Formation test web"));
        Utilisateur awa = participant("awa", web, true);
        awa.setStatut(StatutCompte.SUSPENDU_INACTIF);
        utilisateurDepot.saveAndFlush(awa);
        Offre offre = offre(web);

        serviceNotification.notifierNouvelleOffre(offre.getId());

        verify(serviceEmail, never()).envoyerNouvelleOffre(any(), any());
        assertThat(notificationDepot.count()).isZero();
    }

    @Test
    void neNotifiePasDeuxFoisLaMemeOffre() {
        Formation web = formationDepot.save(new Formation("Formation test web"));
        participant("awa", web, true);
        Offre offre = offre(web);

        serviceNotification.notifierNouvelleOffre(offre.getId());
        serviceNotification.notifierNouvelleOffre(offre.getId());

        verify(serviceEmail, times(1)).envoyerNouvelleOffre(any(), any());
        assertThat(notificationDepot.count()).isEqualTo(1);
    }

    @Test
    void ignoreUneOffreCloturee() {
        Formation web = formationDepot.save(new Formation("Formation test web"));
        participant("awa", web, true);
        Offre offre = offre(web);
        offre.setStatut(StatutOffre.CLOTUREE);
        offreDepot.saveAndFlush(offre);

        serviceNotification.notifierNouvelleOffre(offre.getId());

        verify(serviceEmail, never()).envoyerNouvelleOffre(any(), any());
        assertThat(notificationDepot.count()).isZero();
    }

    /**
     * Crée un participant actif avec un parcours dans la formation, sa période
     * validée ou en attente.
     */
    private Utilisateur participant(String prenom, Formation formation, boolean valide) {
        Utilisateur participant = utilisateurDepot.save(new Utilisateur("Test", prenom, prenom + "@exemple.com",
                Role.PARTICIPANT, StatutCompte.ACTIF));
        Parcours parcours = new Parcours(participant, formation);
        PeriodeParcours periode = parcours.ajouterPeriode(StatutParcours.TERMINEE, null, null, false);
        if (valide) {
            periode.valider();
        }
        parcoursDepot.saveAndFlush(parcours);
        return participant;
    }

    /** Crée une offre active qui cible la formation. */
    private Offre offre(Formation formation) {
        Utilisateur admin = utilisateurDepot.save(new Utilisateur("Test", "Admin", "admin.test@exemple.com",
                Role.ADMIN, StatutCompte.ACTIF));
        Offre offre = new Offre("Stage développeur Java", "Orange", "STAGE", "Description de test", "Java",
                "rh@exemple.com", admin);
        offre.getFormations().add(formation);
        return offreDepot.saveAndFlush(offre);
    }
}