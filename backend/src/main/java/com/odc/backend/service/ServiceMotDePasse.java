package com.odc.backend.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.ParametresNotificationDepot;
import com.odc.backend.dto.MessageReponse;
import com.odc.backend.dto.MotDePasseRequete;
import com.odc.backend.entite.ParametresNotification;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.TypeJeton;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.AccesRefuseException;
import com.odc.backend.exception.ConflitException;

/**
 * Création du mot de passe : activation du compte (US 01, RG 03).
 * Le mot de passe est haché avec BCrypt (coût 12) et n'est jamais écrit dans les journaux.
 */
@Service
public class ServiceMotDePasse {

    static final String MESSAGE_ACTIVATION = "Votre compte est activé. Vous pouvez maintenant vous connecter.";

    private static final Logger journal = LoggerFactory.getLogger(ServiceMotDePasse.class);

    private final ServiceJeton serviceJeton;
    private final PasswordEncoder encodeurMotDePasse;
    private final ParametresNotificationDepot parametresNotificationDepot;

    public ServiceMotDePasse(ServiceJeton serviceJeton,
            PasswordEncoder encodeurMotDePasse,
            ParametresNotificationDepot parametresNotificationDepot) {
        this.serviceJeton = serviceJeton;
        this.encodeurMotDePasse = encodeurMotDePasse;
        this.parametresNotificationDepot = parametresNotificationDepot;
    }

    /**
     * Active le compte avec le lien reçu par e-mail : le jeton ACTIVATION est
     * valable 72 heures et ne sert qu'une fois (410 au-delà). Le compte passe de
     * INVITATION_ENVOYEE à ACTIF et reçoit ses paramètres de notification par défaut.
     */
    @Transactional
    public MessageReponse activer(MotDePasseRequete requete) {
        Utilisateur utilisateur = serviceJeton.consommerJeton(requete.jeton(), TypeJeton.ACTIVATION);

        if (utilisateur.getStatut() == StatutCompte.SUSPENDU_INACTIF) {
            throw new AccesRefuseException("Ce compte est suspendu. Contactez un administrateur.");
        }
        if (utilisateur.getStatut() == StatutCompte.ACTIF) {
            throw new ConflitException("Ce compte est déjà activé : connectez-vous.");
        }

        changerMotDePasse(utilisateur, requete.motDePasse());
        activerCompte(utilisateur);
        // Les autres liens d'activation encore valables ne servent plus
        serviceJeton.invaliderJetons(utilisateur, TypeJeton.ACTIVATION);

        journal.info("Compte activé : utilisateur id {}", utilisateur.getId());
        return new MessageReponse(MESSAGE_ACTIVATION);
    }

    /** Hache le mot de passe et remet à zéro les échecs de connexion. */
    private void changerMotDePasse(Utilisateur utilisateur, String motDePasse) {
        utilisateur.setMotDePasse(encodeurMotDePasse.encode(motDePasse));
        utilisateur.setNombreEchecs(0);
        utilisateur.setBloqueJusqua(null);
    }

    /** INVITATION_ENVOYEE devient ACTIF ; un participant reçoit ses paramètres par défaut (tout activé). */
    private void activerCompte(Utilisateur utilisateur) {
        utilisateur.setStatut(StatutCompte.ACTIF);
        if (utilisateur.getRole() == Role.PARTICIPANT
                && !parametresNotificationDepot.existsById(utilisateur.getId())) {
            parametresNotificationDepot.save(new ParametresNotification(utilisateur));
        }
    }
}
