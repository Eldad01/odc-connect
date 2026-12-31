package com.odc.backend.configuration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Contrôle au démarrage, en production seulement (app.production, variable
 * APP_PRODUCTION) : l'API refuse de démarrer si Gmail n'est pas configuré (sans
 * e-mail, personne ne peut activer son compte ni réinitialiser son mot de passe),
 * ou si les liens des e-mails seraient écrits dans les journaux (ils contiennent
 * un jeton valide).
 */
@Component
public class VerificationConfigurationProduction {

    static final String GMAIL_ABSENT = "Démarrage refusé : Gmail n'est pas configuré en production. "
            + "Renseignez MAIL_USERNAME et MAIL_PASSWORD dans deploiement/.env.prod : sans e-mail, "
            + "personne ne peut activer son compte ni réinitialiser son mot de passe.";
    static final String LIENS_AFFICHES = "Démarrage refusé : app.email.afficher-liens (EMAIL_AFFICHER_LIENS) "
            + "est vrai en production. Les liens d'activation et de réinitialisation, avec leur jeton, "
            + "seraient écrits dans les journaux. Retirez EMAIL_AFFICHER_LIENS ou mettez-la à false.";

    public VerificationConfigurationProduction(@Value("${app.production:false}") boolean production,
            @Value("${spring.mail.username:}") String utilisateurGmail,
            @Value("${spring.mail.password:}") String motDePasseGmail,
            @Value("${app.email.afficher-liens:false}") boolean afficherLiens) {
        verifier(production, utilisateurGmail, motDePasseGmail, afficherLiens);
    }

    static void verifier(boolean production, String utilisateurGmail, String motDePasseGmail,
            boolean afficherLiens) {
        if (!production) {
            return;
        }
        if (afficherLiens) {
            throw new IllegalStateException(LIENS_AFFICHES);
        }
        if (utilisateurGmail == null || utilisateurGmail.isBlank() || motDePasseGmail == null
                || motDePasseGmail.isBlank()) {
            throw new IllegalStateException(GMAIL_ABSENT);
        }
    }
}
