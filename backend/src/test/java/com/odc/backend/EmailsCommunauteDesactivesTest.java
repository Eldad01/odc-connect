package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.NotificationDepot;
import com.odc.backend.depot.OffreDepot;
import com.odc.backend.depot.ParcoursDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.ParticipantCreationRequete;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Offre;
import com.odc.backend.entite.Parcours;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.StatutParcours;
import com.odc.backend.entite.TypeNotification;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.service.ServiceEmail;
import com.odc.backend.service.ServiceMotDePasse;
import com.odc.backend.service.ServiceNotification;
import com.odc.backend.service.ServiceParticipant;

/**
 * Lot 13 : e-mails « nouvelle offre » et « rappel d'offre » désactivés
 * (app.email.notifications-communaute faux, la valeur par défaut). Les
 * notifications dans l'application sont créées comme avant ; les e-mails de
 * compte partent toujours. L'ancien comportement (e-mails envoyés) est testé
 * par NotificationNouvelleOffreTest et TachesPlanifieesTest, avec
 * {@link AncienComportement}.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class EmailsCommunauteDesactivesTest {

    @Autowired
    private ServiceNotification serviceNotification;
    @Autowired
    private ServiceMotDePasse serviceMotDePasse;
    @Autowired
    private ServiceParticipant serviceParticipant;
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

    @Value("${app.email.notifications-communaute}")
    private boolean reglage;

    @MockitoBean
    private ServiceEmail serviceEmail;

    @Test
    void leReglageEstFauxParDefaut() {
        assertThat(reglage).isFalse();
    }

    @Test
    void nouvelleOffreNotifieeDansLApplicationSansEMail() {
        Formation web = formationDepot.save(new Formation("Formation test web"));
        Utilisateur awa = participant("awa", web);
        Offre offre = offre("Stage Java", web, null);

        serviceNotification.notifierNouvelleOffre(offre.getId());

        verify(serviceEmail, never()).envoyerNouvelleOffre(any(), any());
        assertThat(notificationDepot.findAll()).singleElement().satisfies(notification -> {
            assertThat(notification.getType()).isEqualTo(TypeNotification.NOUVELLE_OFFRE);
            assertThat(notification.getParticipant().getId()).isEqualTo(awa.getId());
        });
    }

    @Test
    void rappelGardeDansLApplicationSansEMailEtSansDoublon() {
        Formation web = formationDepot.save(new Formation("Formation test web"));
        participant("awa", web);
        offre("Offre proche", web, LocalDateTime.now().plusHours(10));

        int premier = serviceNotification.envoyerRappels(LocalDateTime.now());
        int second = serviceNotification.envoyerRappels(LocalDateTime.now());

        assertThat(premier).isEqualTo(1);
        assertThat(second).isZero();
        verify(serviceEmail, never()).envoyerRappel(any(), any());
        assertThat(notificationDepot.findAll()).extracting(notification -> notification.getType())
                .containsExactly(TypeNotification.RAPPEL);
    }

    @Test
    void lesEMailsDeComptePartentToujours() {
        Formation web = formationDepot.save(new Formation("Formation test web"));
        Utilisateur awa = participant("awa", web);

        serviceMotDePasse.demanderReinitialisation(awa.getEmail());
        serviceParticipant.inscrire(new ParticipantCreationRequete("Kaboré", "Ben", "ben.compte@exemple.com",
                web.getId(), StatutParcours.TERMINEE));

        verify(serviceEmail).envoyerMotDePasseOublie(eq(awa), anyString());
        verify(serviceEmail).envoyerInvitation(any(), anyString());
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

    /** Offre active qui cible la formation, avec sa date limite (ou sans). */
    private Offre offre(String titre, Formation formation, LocalDateTime dateLimite) {
        Utilisateur admin = utilisateurDepot.save(new Utilisateur("Test", "admin", "admin.lot13@exemple.com",
                Role.ADMIN, StatutCompte.ACTIF));
        Offre offre = new Offre(titre, "Orange", "STAGE", "Description", "Java", "rh@exemple.com", admin);
        offre.setDateLimite(dateLimite);
        offre.getFormations().add(formation);
        return offreDepot.saveAndFlush(offre);
    }
}
