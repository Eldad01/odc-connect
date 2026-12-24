package com.odc.backend.service;

import java.io.UnsupportedEncodingException;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.core.task.TaskExecutor;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.thymeleaf.ITemplateEngine;
import org.thymeleaf.context.Context;

import com.odc.backend.entite.Offre;
import com.odc.backend.entite.PeriodeParcours;
import com.odc.backend.entite.StatutVerification;
import com.odc.backend.entite.Utilisateur;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;

/**
 * Version réelle de ServiceEmail : envoi par Gmail (SMTP), en arrière-plan,
 * avec 3 nouveaux essais à 30 secondes d'intervalle en cas d'échec (section
 * 3.6).
 */
@Service
@ConditionalOnExpression("!'${spring.mail.username:}'.isBlank()")
public class ServiceEmailReel implements ServiceEmail {

    private static final Logger journal = LoggerFactory.getLogger(ServiceEmailReel.class);

    /** Nombre de nouveaux essais après un premier échec. */
    private static final int NOMBRE_RELANCES = 3;

    private static final DateTimeFormatter FORMAT_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final JavaMailSender envoyeur;
    private final ITemplateEngine modeles;
    private final TaskExecutor executeur;
    private final String expediteur;
    private final String urlFrontend;
    private final long delaiRelanceMs;

    public ServiceEmailReel(JavaMailSender envoyeur, ITemplateEngine modeles,
            @Qualifier("applicationTaskExecutor") TaskExecutor executeur,
            @Value("${spring.mail.username}") String expediteur,
            @Value("${app.frontend.url:http://localhost:4200}") String urlFrontend,
            @Value("${app.mail.delai-relance-ms:30000}") long delaiRelanceMs) {
        this.envoyeur = envoyeur;
        this.modeles = modeles;
        this.executeur = executeur;
        this.expediteur = expediteur;
        this.urlFrontend = urlFrontend;
        this.delaiRelanceMs = delaiRelanceMs;
    }

    @Async
    @Override
    public void envoyerInvitation(Utilisateur participant, String lienActivation) {
        envoyer(participant.getEmail(), "Bienvenue sur ODC CONNECT : activez votre compte",
                "Bienvenue " + participant.getPrenom() + " !",
                "Votre compte ODC CONNECT a été créé. Cliquez sur le bouton pour choisir votre mot de passe. "
                        + "Ce lien est valable 72 heures et ne sert qu'une seule fois.",
                "Activer mon compte", lienActivation);
    }

    @Async
    @Override
    public void envoyerReinitialisationParAdministrateur(Utilisateur participant, String lienReinitialisation) {
        envoyer(participant.getEmail(), "ODC CONNECT : choisissez un nouveau mot de passe",
                "Bonjour " + participant.getPrenom() + ",",
                "Un administrateur de l'ODC a lancé la réinitialisation de votre mot de passe. "
                        + "Cliquez sur le bouton pour en choisir un nouveau. Ce lien est valable une heure.",
                "Choisir un nouveau mot de passe", lienReinitialisation);
    }

    @Async
    @Override
    public void envoyerMotDePasseOublie(Utilisateur utilisateur, String lienReinitialisation) {
        envoyer(utilisateur.getEmail(), "ODC CONNECT : mot de passe oublié",
                "Bonjour " + utilisateur.getPrenom() + ",",
                "Vous avez demandé à réinitialiser votre mot de passe. Ce lien est valable une heure "
                        + "et ne sert qu'une seule fois. Si vous n'êtes pas à l'origine de cette demande, ignorez cet e-mail.",
                "Choisir un nouveau mot de passe", lienReinitialisation);
    }

    @Async
    @Override
    public void envoyerNouvelleOffre(Utilisateur participant, Offre offre) {
        envoyer(participant.getEmail(), "Nouvelle offre : " + offre.getTitre(),
                "Une nouvelle offre pour vous",
                offre.getTitre() + " (" + offre.getOrganisation() + ") vient d'être publiée sur ODC CONNECT "
                        + "et correspond à une de vos formations.",
                "Voir l'offre", lienOffre(offre));
    }

    @Async
    @Override
    public void envoyerRappel(Utilisateur participant, Offre offre) {
        envoyer(participant.getEmail(), "Rappel : " + offre.getTitre() + " se termine dans 24 heures",
                "Plus que 24 heures pour candidater",
                "La date limite de l'offre " + offre.getTitre() + " (" + offre.getOrganisation()
                        + ") arrive dans 24 heures. Ne la manquez pas !",
                "Voir l'offre", lienOffre(offre));
    }

    /**
     * Pas de @Async ici : on lit d'abord la formation dans la transaction de
     * l'appelant
     * (liens LAZY), puis seul l'envoi part en arrière-plan.
     */
    @Override
    public void reponseVerification(Utilisateur participant, PeriodeParcours periode) {
        String formation = periode.getParcours().getFormation().getIntitule() + texteDates(periode);
        String destinataire = participant.getEmail();
        String titre = "Bonjour " + participant.getPrenom() + ",";
        boolean validee = periode.getVerification() == StatutVerification.VALIDE;
        String sujet = validee ? "ODC CONNECT : votre formation a été validée"
                : "ODC CONNECT : votre formation n'a pas été validée";
        String message = validee
                ? "L'administrateur de l'ODC a validé votre formation « " + formation + " ». "
                        + "Vous recevrez désormais les offres qui concernent cette formation."
                : "L'administrateur de l'ODC n'a pas validé votre formation « " + formation + " ». "
                        + "Motif : " + periode.getMotifRefus() + " Vous pouvez corriger votre déclaration "
                        + "depuis votre profil.";
        String lien = urlFrontend + "/profil";
        executeur.execute(() -> envoyer(destinataire, sujet, titre, message, "Voir mon profil", lien));
    }

    /**
     * Remplit le modèle email.html puis l'envoie ; 3 nouveaux essais en cas
     * d'échec.
     */
    private void envoyer(String destinataire, String sujet, String titre, String message, String texteBouton,
            String lien) {
        Context valeurs = new Context(Locale.FRENCH);
        valeurs.setVariable("titre", titre);
        valeurs.setVariable("message", message);
        valeurs.setVariable("texteBouton", texteBouton);
        valeurs.setVariable("lien", lien);
        String html = modeles.process("emails/email", valeurs);

        for (int essai = 0; essai <= NOMBRE_RELANCES; essai++) {
            try {
                MimeMessage mail = envoyeur.createMimeMessage();
                MimeMessageHelper aide = new MimeMessageHelper(mail, "UTF-8");
                aide.setFrom(expediteur, "ODC CONNECT");
                aide.setTo(destinataire);
                aide.setSubject(sujet);
                aide.setText(html, true);
                envoyeur.send(mail);
                return;
            } catch (MailException | MessagingException | UnsupportedEncodingException e) {
                boolean quota = estErreurDeQuota(e);
                if (essai == NOMBRE_RELANCES) {
                    if (quota) {
                        journal.error("Quota d'envoi Gmail atteint (500 destinataires par jour pour un compte "
                                + "gratuit) : l'e-mail « {} » n'est pas parti apres {} essais.", sujet,
                                NOMBRE_RELANCES + 1);
                    } else {
                        journal.error("Echec definitif de l'e-mail « {} » apres {} essais : {}", sujet,
                                NOMBRE_RELANCES + 1, e.getMessage());
                    }
                    return;
                }
                journal.warn("Echec de l'e-mail « {} » (essai {}{}), nouvel essai dans {} ms", sujet, essai + 1,
                        quota ? ", quota Gmail atteint" : "", delaiRelanceMs);
                attendre();
            }
        }
    }

    /**
     * Vrai si Gmail refuse l'envoi parce que la limite quotidienne est atteinte
     * (code SMTP 5.4.5 ou message « quota » / « limit exceeded »), en cherchant
     * dans toute la chaîne des causes.
     */
    static boolean estErreurDeQuota(Throwable erreur) {
        for (Throwable cause = erreur; cause != null; cause = cause.getCause()) {
            String message = cause.getMessage();
            if (message != null) {
                String texte = message.toLowerCase(Locale.ROOT);
                if (texte.contains("5.4.5") || texte.contains("quota") || texte.contains("limit exceeded")) {
                    return true;
                }
            }
        }
        return false;
    }

    private String lienOffre(Offre offre) {
        return urlFrontend + "/offres/" + offre.getId();
    }

    /**
     * « (du 06/01/2025 au 27/06/2025) », ou une seule date, ou rien si les dates
     * sont vides.
     */
    private static String texteDates(PeriodeParcours periode) {
        if (periode.getDateDebut() != null && periode.getDateFin() != null) {
            return " (du " + periode.getDateDebut().format(FORMAT_DATE) + " au "
                    + periode.getDateFin().format(FORMAT_DATE) + ")";
        }
        if (periode.getDateDebut() != null) {
            return " (depuis le " + periode.getDateDebut().format(FORMAT_DATE) + ")";
        }
        return "";
    }

    private void attendre() {
        try {
            Thread.sleep(delaiRelanceMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}