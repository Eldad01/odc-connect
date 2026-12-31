package com.odc.backend.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;

import com.odc.backend.entite.Offre;
import com.odc.backend.entite.PeriodeParcours;
import com.odc.backend.entite.Utilisateur;

/**
 * Version provisoire de ServiceEmail : elle n'envoie rien, elle écrit seulement
 * dans les journaux.
 * Active quand aucune adresse Gmail n'est configurée (MAIL_USERNAME vide), par
 * exemple sur le poste d'un membre ou dans les tests. Sinon, c'est
 * ServiceEmailReel qui est utilisé.
 * <p>
 * Les journaux ne contiennent jamais d'adresse en clair (a***@exemple.com) ni,
 * par défaut, de lien : un lien contient un jeton valide. En développement
 * seulement, app.email.afficher-liens=true (EMAIL_AFFICHER_LIENS) ajoute le lien
 * complet, pour activer un compte sans boîte mail. Interdit en production.
 */
@Service
@EnvoiDirect
@ConditionalOnExpression("'${spring.mail.username:}'.isBlank()")
public class ServiceEmailProvisoire implements ServiceEmail {

    private static final Logger journal = LoggerFactory.getLogger(ServiceEmailProvisoire.class);

    private final boolean afficherLiens;

    public ServiceEmailProvisoire(@Value("${app.email.afficher-liens:false}") boolean afficherLiens) {
        this.afficherLiens = afficherLiens;
    }

    @Override
    public void envoyerInvitation(Utilisateur participant, String lienActivation) {
        avecLien("Invitation", participant, lienActivation);
    }

    @Override
    public void envoyerReinitialisationParAdministrateur(Utilisateur participant, String lienReinitialisation) {
        avecLien("Reinitialisation (administrateur)", participant, lienReinitialisation);
    }

    @Override
    public void envoyerMotDePasseOublie(Utilisateur utilisateur, String lienReinitialisation) {
        avecLien("Mot de passe oublie", utilisateur, lienReinitialisation);
    }

    @Override
    public void envoyerNouvelleOffre(Utilisateur participant, Offre offre) {
        journal.info("[E-MAIL PROVISOIRE] Nouvelle offre {} pour {}", offre.getId(), masquer(participant.getEmail()));
    }

    @Override
    public void envoyerRappel(Utilisateur participant, Offre offre) {
        journal.info("[E-MAIL PROVISOIRE] Rappel pour l'offre {} pour {}", offre.getId(),
                masquer(participant.getEmail()));
    }

    @Override
    public void reponseVerification(Utilisateur participant, PeriodeParcours periode) {
        journal.info("[E-MAIL PROVISOIRE] Verification de la periode {} ({}) pour {}", periode.getId(),
                periode.getVerification(), masquer(participant.getEmail()));
    }

    private void avecLien(String type, Utilisateur destinataire, String lien) {
        if (afficherLiens) {
            journal.info("[E-MAIL PROVISOIRE] {} pour {} : {}", type, masquer(destinataire.getEmail()), lien);
        } else {
            journal.info("[E-MAIL PROVISOIRE] {} pour {} (lien masque, voir app.email.afficher-liens)", type,
                    masquer(destinataire.getEmail()));
        }
    }

    /** a***@exemple.com : la première lettre et le domaine seulement. */
    static String masquer(String email) {
        if (email == null || email.isBlank()) {
            return "(adresse vide)";
        }
        int arobase = email.indexOf('@');
        if (arobase <= 0) {
            return "***";
        }
        return email.charAt(0) + "***" + email.substring(arobase);
    }
}
