package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Properties;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.task.TaskExecutor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.thymeleaf.ITemplateEngine;
import org.thymeleaf.context.IContext;

import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Offre;
import com.odc.backend.entite.Parcours;
import com.odc.backend.entite.PeriodeParcours;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.StatutParcours;
import com.odc.backend.entite.Utilisateur;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;

/**
 * Tests de ServiceEmailReel, sans Gmail : l'envoyeur et les modèles sont
 * simulés (Mockito).
 */
@ExtendWith(OutputCaptureExtension.class)
class ServiceEmailReelTest {

    private final JavaMailSender envoyeur = mock(JavaMailSender.class);
    private final ITemplateEngine modeles = mock(ITemplateEngine.class);

    // exécuteur « immédiat » : dans les tests, le travail confié est fait tout de
    // suite, sans fil à part
    private final TaskExecutor executeurImmediat = Runnable::run;

    // délai de 0 ms : les tests n'attendent pas 30 secondes entre deux essais
    private final ServiceEmailReel service = new ServiceEmailReel(envoyeur, modeles, executeurImmediat,
            "odc.connect@gmail.com", "http://localhost:4200", 0);

    private final Utilisateur awa = new Utilisateur("Traore", "Awa", "awa@exemple.com", Role.PARTICIPANT,
            StatutCompte.ACTIF);

    @BeforeEach
    void preparer() {
        when(envoyeur.createMimeMessage()).thenAnswer(appel -> new MimeMessage(Session.getInstance(new Properties())));
        when(modeles.process(eq("emails/email"), any(IContext.class))).thenReturn("<p>contenu</p>");
    }

    @Test
    void envoieUneSeuleFoisQuandToutVaBien() throws Exception {
        service.envoyerInvitation(awa, "http://localhost:4200/activation?token=abc");

        ArgumentCaptor<MimeMessage> capture = ArgumentCaptor.forClass(MimeMessage.class);
        verify(envoyeur, times(1)).send(capture.capture());
        MimeMessage mail = capture.getValue();
        assertThat(mail.getAllRecipients()[0].toString()).isEqualTo("awa@exemple.com");
        assertThat(mail.getSubject()).contains("activez votre compte");
    }

    @Test
    void reessaieApresDeuxEchecsPuisReussit() {
        doThrow(new MailSendException("Gmail indisponible"))
                .doThrow(new MailSendException("Gmail indisponible"))
                .doNothing()
                .when(envoyeur).send(any(MimeMessage.class));

        service.envoyerInvitation(awa, "lien");

        verify(envoyeur, times(3)).send(any(MimeMessage.class));
    }

    @Test
    void abandonneApresQuatreEssais() {
        doThrow(new MailSendException("Gmail indisponible")).when(envoyeur).send(any(MimeMessage.class));

        service.envoyerInvitation(awa, "lien");

        verify(envoyeur, times(4)).send(any(MimeMessage.class));
    }

    @Test
    void signaleClairementLeQuotaGmailDansLesJournaux(CapturedOutput journaux) {
        MailSendException quota = new MailSendException("Echec SMTP",
                new RuntimeException("550 5.4.5 Daily user sending limit exceeded."));
        doThrow(quota).when(envoyeur).send(any(MimeMessage.class));

        service.envoyerInvitation(awa, "http://localhost:4200/activation?token=secret123");

        verify(envoyeur, times(4)).send(any(MimeMessage.class));
        assertThat(journaux.getOut()).contains("Quota d'envoi Gmail atteint")
                .doesNotContain("secret123").doesNotContain("awa@exemple.com");
    }

    @Test
    void reconnaitUneErreurDeQuotaSeulementQuandGmailLaSignale() {
        assertThat(ServiceEmailReel.estErreurDeQuota(new MailSendException("Daily sending quota exceeded")))
                .isTrue();
        assertThat(ServiceEmailReel.estErreurDeQuota(
                new MailSendException("Echec", new RuntimeException("550 5.4.5 limit")))).isTrue();
        assertThat(ServiceEmailReel.estErreurDeQuota(new MailSendException("Gmail indisponible"))).isFalse();
        assertThat(ServiceEmailReel.estErreurDeQuota(new MailSendException((String) null))).isFalse();
    }

    @Test
    void laNotificationContientLeTitreEtLeLienDeLOffre() {
        Offre offre = mock(Offre.class);
        when(offre.getId()).thenReturn(42L);
        when(offre.getTitre()).thenReturn("Stage développeur Java");
        when(offre.getOrganisation()).thenReturn("Orange");

        service.envoyerNouvelleOffre(awa, offre);

        ArgumentCaptor<IContext> valeurs = ArgumentCaptor.forClass(IContext.class);
        verify(modeles).process(eq("emails/email"), valeurs.capture());
        assertThat(valeurs.getValue().getVariable("lien")).isEqualTo("http://localhost:4200/offres/42");
        assertThat((String) valeurs.getValue().getVariable("message")).contains("Stage développeur Java");
    }

    @Test
    void periodeValideeAvecLaFormationEtLesDates() throws Exception {
        PeriodeParcours periode = periode();
        periode.valider();

        service.reponseVerification(awa, periode);

        assertThat(messageEnvoye()).contains("a validé", "Développement web", "(du 06/01/2025 au 27/06/2025)");
        ArgumentCaptor<MimeMessage> capture = ArgumentCaptor.forClass(MimeMessage.class);
        verify(envoyeur).send(capture.capture());
        assertThat(capture.getValue().getSubject()).contains("validée");
    }

    @Test
    void periodeRefuseeAvecLeMotif() {
        PeriodeParcours periode = periode();
        periode.refuser("L'attestation est illisible.");

        service.reponseVerification(awa, periode);

        assertThat(messageEnvoye()).contains("n'a pas validé", "Motif : L'attestation est illisible.");
    }

    /**
     * Une période de « Développement web », du 06/01/2025 au 27/06/2025, construite
     * sans base.
     */
    private PeriodeParcours periode() {
        Parcours parcours = new Parcours(awa, new Formation("Développement web"));
        return parcours.ajouterPeriode(StatutParcours.TERMINEE, LocalDate.of(2025, 1, 6), LocalDate.of(2025, 6, 27),
                true);
    }

    /** Le texte « message » donné au modèle email.html. */
    private String messageEnvoye() {
        ArgumentCaptor<IContext> valeurs = ArgumentCaptor.forClass(IContext.class);
        verify(modeles).process(eq("emails/email"), valeurs.capture());
        return (String) valeurs.getValue().getVariable("message");
    }
}