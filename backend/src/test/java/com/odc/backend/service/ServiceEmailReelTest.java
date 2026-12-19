package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Properties;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.thymeleaf.ITemplateEngine;
import org.thymeleaf.context.IContext;

import com.odc.backend.entite.Offre;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;

/**
 * Tests de ServiceEmailReel, sans Gmail : l'envoyeur et les modèles sont
 * simulés (Mockito).
 */
class ServiceEmailReelTest {

    private final JavaMailSender envoyeur = mock(JavaMailSender.class);
    private final ITemplateEngine modeles = mock(ITemplateEngine.class);

    // délai de 0 ms : les tests n'attendent pas 30 secondes entre deux essais
    private final ServiceEmailReel service = new ServiceEmailReel(envoyeur, modeles, "odc.connect@gmail.com",
            "http://localhost:4200", 0);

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
}