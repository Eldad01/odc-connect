package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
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
import org.springframework.web.util.HtmlUtils;
import org.thymeleaf.ITemplateEngine;
import org.thymeleaf.context.IContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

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
 * Tests de ServiceEmailReel, sans Gmail : l'envoyeur est simulé (Mockito) ; les
 * vrais modèles Thymeleaf de templates/emails sont remplis, et un espion
 * Mockito vérifie quel modèle est utilisé.
 */
@ExtendWith(OutputCaptureExtension.class)
class ServiceEmailReelTest {

    private final JavaMailSender envoyeur = mock(JavaMailSender.class);
    private final ITemplateEngine modeles = spy(moteurThymeleaf());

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
    void lEchecDefinitifNEcritPasLAdresseDuDestinataire(CapturedOutput journaux) {
        doThrow(new MailSendException("Invalid Addresses: awa@exemple.com")).when(envoyeur)
                .send(any(MimeMessage.class));

        service.envoyerInvitation(awa, "lien");

        assertThat(journaux.getOut()).contains("Echec definitif").contains("MailSendException")
                .doesNotContain("awa@exemple.com");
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
    void laNotificationContientLeTitreEtLeLienDeLOffre() throws Exception {
        Offre offre = mock(Offre.class);
        when(offre.getId()).thenReturn(42L);
        when(offre.getTitre()).thenReturn("Stage développeur Java");
        when(offre.getOrganisation()).thenReturn("Orange");

        service.envoyerNouvelleOffre(awa, offre);

        verify(modeles).process(eq("emails/nouvelle-offre"), any(IContext.class));
        assertThat(sujetEnvoye()).isEqualTo("Nouvelle offre : Stage développeur Java");
        assertThat(htmlEnvoye()).contains("Une nouvelle offre pour vous",
                "Stage développeur Java (Orange) vient d'être publiée sur ODC CONNECT",
                "href=\"http://localhost:4200/offres/42\"", "Voir l'offre");
    }

    @Test
    void invitationAvecLePrenomEtLeLienDActivation() throws Exception {
        service.envoyerInvitation(awa, "http://localhost:4200/activation?token=abc");

        verify(modeles).process(eq("emails/invitation"), any(IContext.class));
        assertThat(htmlEnvoye()).contains("Bienvenue Awa !", "Votre compte ODC CONNECT a été créé",
                "valable 72 heures", "Activer mon compte",
                "href=\"http://localhost:4200/activation?token=abc\"");
    }

    @Test
    void reinitialisationParLAdministrateurAvecLePrenomEtLeLien() throws Exception {
        service.envoyerReinitialisationParAdministrateur(awa, "http://localhost:4200/nouveau-mot-de-passe?token=r1");

        verify(modeles).process(eq("emails/reinitialisation-administrateur"), any(IContext.class));
        assertThat(sujetEnvoye()).isEqualTo("ODC CONNECT : choisissez un nouveau mot de passe");
        assertThat(htmlEnvoye()).contains("Bonjour Awa,", "Un administrateur de l'ODC a lancé la réinitialisation",
                "Choisir un nouveau mot de passe", "href=\"http://localhost:4200/nouveau-mot-de-passe?token=r1\"");
    }

    @Test
    void motDePasseOublieAvecLePrenomEtLeLien() throws Exception {
        service.envoyerMotDePasseOublie(awa, "http://localhost:4200/nouveau-mot-de-passe?token=o1");

        verify(modeles).process(eq("emails/mot-de-passe-oublie"), any(IContext.class));
        assertThat(sujetEnvoye()).isEqualTo("ODC CONNECT : mot de passe oublié");
        assertThat(htmlEnvoye()).contains("Bonjour Awa,", "Vous avez demandé à réinitialiser votre mot de passe",
                "ignorez cet e-mail", "href=\"http://localhost:4200/nouveau-mot-de-passe?token=o1\"");
    }

    @Test
    void rappelAvecLeTitreDeLOffreEtSonLien() throws Exception {
        Offre offre = mock(Offre.class);
        when(offre.getId()).thenReturn(7L);
        when(offre.getTitre()).thenReturn("Stage data");
        when(offre.getOrganisation()).thenReturn("Orange");

        service.envoyerRappel(awa, offre);

        verify(modeles).process(eq("emails/rappel"), any(IContext.class));
        assertThat(sujetEnvoye()).isEqualTo("Rappel : Stage data se termine dans 24 heures");
        assertThat(htmlEnvoye()).contains("Plus que 24 heures pour candidater",
                "La date limite de l'offre Stage data (Orange) arrive dans 24 heures",
                "href=\"http://localhost:4200/offres/7\"", "Voir l'offre");
    }

    @Test
    void chaqueModeleReprendLaMiseEnPageCommune() throws Exception {
        service.envoyerInvitation(awa, "http://localhost:4200/activation?token=abc");

        assertThat(htmlEnvoye()).startsWith("<!DOCTYPE html>")
                .contains("<title>Bienvenue Awa !</title>", "background:#ff7900",
                        "Si le bouton ne fonctionne pas, copiez ce lien dans votre navigateur",
                        "Orange Digital Center Ouagadougou")
                .doesNotContain("th:fragment", "th:replace", "xmlns:th", "Mise en page commune");
    }

    @Test
    void periodeValideeAvecLaFormationEtLesDates() throws Exception {
        PeriodeParcours periode = periode();
        periode.valider();

        service.reponseVerification(awa, periode);

        verify(modeles).process(eq("emails/reponse-verification"), any(IContext.class));
        assertThat(htmlEnvoye()).contains("Bonjour Awa,",
                "a validé votre formation « Développement web (du 06/01/2025 au 27/06/2025) »",
                "Vous recevrez désormais les offres", "href=\"http://localhost:4200/profil\"")
                .doesNotContain("Motif");
        assertThat(sujetEnvoye()).contains("validée");
    }

    @Test
    void periodeRefuseeAvecLeMotif() throws Exception {
        PeriodeParcours periode = periode();
        periode.refuser("L'attestation est illisible.");

        service.reponseVerification(awa, periode);

        verify(modeles).process(eq("emails/reponse-verification"), any(IContext.class));
        assertThat(htmlEnvoye()).contains("n'a pas validé", "Motif : L'attestation est illisible.",
                "Vous pouvez corriger votre déclaration depuis votre profil")
                .doesNotContain("Vous recevrez désormais");
        assertThat(sujetEnvoye()).contains("n'a pas été validée");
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

    /** Le HTML de l'e-mail envoyé, entités (&#39; …) décodées pour la lecture. */
    private String htmlEnvoye() throws Exception {
        return HtmlUtils.htmlUnescape((String) mailEnvoye().getContent());
    }

    private String sujetEnvoye() throws Exception {
        return mailEnvoye().getSubject();
    }

    private MimeMessage mailEnvoye() {
        ArgumentCaptor<MimeMessage> capture = ArgumentCaptor.forClass(MimeMessage.class);
        verify(envoyeur).send(capture.capture());
        return capture.getValue();
    }

    /** Le même moteur que Spring Boot : modèles lus dans src/main/resources/templates. */
    private static ITemplateEngine moteurThymeleaf() {
        ClassLoaderTemplateResolver resolveur = new ClassLoaderTemplateResolver();
        resolveur.setPrefix("templates/");
        resolveur.setSuffix(".html");
        resolveur.setTemplateMode(TemplateMode.HTML);
        resolveur.setCharacterEncoding("UTF-8");
        SpringTemplateEngine moteur = new SpringTemplateEngine();
        moteur.setTemplateResolver(resolveur);
        return moteur;
    }
}