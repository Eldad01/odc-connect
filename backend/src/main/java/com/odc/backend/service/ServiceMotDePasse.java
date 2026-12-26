package com.odc.backend.service;

import java.time.Clock;
import java.time.LocalDateTime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.odc.backend.depot.JetonDepot;
import com.odc.backend.depot.ParametresNotificationDepot;
import com.odc.backend.depot.UtilisateurDepot;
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
 * Création du mot de passe : activation du compte (US 01, RG 03) et mot de
 * passe oublié (US 07, RG 10). Le mot de passe est haché avec BCrypt (coût 12)
 * et n'est jamais écrit dans les journaux.
 * <p>
 * Le calcul BCrypt (environ 0,3 s de processeur) se fait hors de toute
 * transaction, pour ne tenir aucune connexion à la base pendant ce temps :
 * <ol>
 * <li>transaction courte : le lien est consommé et le compte vérifié (un lien
 * refusé ne coûte aucun calcul BCrypt) ;</li>
 * <li>calcul BCrypt, sans transaction ;</li>
 * <li>transaction courte : le compte, relu et verrouillé, reçoit son mot de passe.</li>
 * </ol>
 */
@Service
public class ServiceMotDePasse {

    /** RG 10 : 3 demandes de réinitialisation par heure au maximum pour un compte. */
    static final int DEMANDES_PAR_HEURE = 3;

    static final String MESSAGE_ACTIVATION = "Votre compte est activé. Vous pouvez maintenant vous connecter.";
    static final String MESSAGE_DEMANDE = "Si cette adresse correspond à un compte actif, un lien pour créer "
            + "un nouveau mot de passe vient d'y être envoyé. Il est valable une heure.";
    static final String MESSAGE_NOUVEAU = "Votre mot de passe a été modifié. Vous pouvez maintenant vous connecter.";

    private static final Logger journal = LoggerFactory.getLogger(ServiceMotDePasse.class);

    private final ServiceJeton serviceJeton;
    private final PasswordEncoder encodeurMotDePasse;
    private final ParametresNotificationDepot parametresNotificationDepot;
    private final UtilisateurDepot utilisateurDepot;
    private final JetonDepot jetonDepot;
    private final ServiceEmail serviceEmail;
    private final LiensFrontend liensFrontend;
    private final Clock horloge;
    /** Transactions courtes avant et après le calcul BCrypt. */
    private final TransactionTemplate transaction;

    public ServiceMotDePasse(ServiceJeton serviceJeton,
            PasswordEncoder encodeurMotDePasse,
            ParametresNotificationDepot parametresNotificationDepot,
            UtilisateurDepot utilisateurDepot,
            JetonDepot jetonDepot,
            ServiceEmail serviceEmail,
            LiensFrontend liensFrontend,
            Clock horloge,
            PlatformTransactionManager gestionnaireTransactions) {
        this.serviceJeton = serviceJeton;
        this.encodeurMotDePasse = encodeurMotDePasse;
        this.parametresNotificationDepot = parametresNotificationDepot;
        this.utilisateurDepot = utilisateurDepot;
        this.jetonDepot = jetonDepot;
        this.serviceEmail = serviceEmail;
        this.liensFrontend = liensFrontend;
        this.horloge = horloge;
        this.transaction = new TransactionTemplate(gestionnaireTransactions);
    }

    // ---------- Activation (US 01) ----------

    /**
     * Active le compte avec le lien reçu par e-mail : le jeton ACTIVATION est
     * valable 72 heures et ne sert qu'une fois (410 au-delà). Le compte passe de
     * INVITATION_ENVOYEE à ACTIF et reçoit ses paramètres de notification par défaut.
     * Pas de @Transactional : le calcul BCrypt se fait entre deux transactions courtes.
     */
    public MessageReponse activer(MotDePasseRequete requete) {
        // 1. Lien consommé et compte vérifié
        Long id = transaction.execute(statut -> {
            Utilisateur utilisateur = serviceJeton.consommerJeton(requete.jeton(), TypeJeton.ACTIVATION);
            verifierActivation(utilisateur);
            return utilisateur.getId();
        });

        // 2. BCrypt, sans connexion à la base
        String empreinte = encodeurMotDePasse.encode(requete.motDePasse());

        // 3. Mot de passe enregistré et compte activé
        transaction.executeWithoutResult(statut -> {
            Utilisateur utilisateur = compteVerrouille(id);
            verifierActivation(utilisateur);
            changerMotDePasse(utilisateur, empreinte);
            activerCompte(utilisateur);
            // Les autres liens d'activation encore valables ne servent plus
            serviceJeton.invaliderJetons(utilisateur, TypeJeton.ACTIVATION);
        });

        journal.info("Compte activé : utilisateur id {}", id);
        return new MessageReponse(MESSAGE_ACTIVATION);
    }

    private static void verifierActivation(Utilisateur utilisateur) {
        refuserSiSuspendu(utilisateur);
        if (utilisateur.getStatut() == StatutCompte.ACTIF) {
            throw new ConflitException("Ce compte est déjà activé : connectez-vous.");
        }
    }

    // ---------- Mot de passe oublié (US 07) ----------

    /**
     * Envoie un lien de réinitialisation (valable 1 heure) si l'adresse
     * correspond à un compte ACTIF. La réponse est toujours la même, que
     * l'adresse soit inscrite ou non : on ne révèle pas les comptes existants.
     * Au-delà de 3 demandes dans l'heure, rien n'est envoyé (RG 10).
     */
    @Transactional
    public MessageReponse demanderReinitialisation(String email) {
        utilisateurDepot.findByEmailIgnoreCase(email.trim())
                .filter(utilisateur -> utilisateur.getStatut() == StatutCompte.ACTIF)
                .ifPresent(this::envoyerLienReinitialisation);
        return new MessageReponse(MESSAGE_DEMANDE);
    }

    /**
     * Enregistre le nouveau mot de passe avec le lien reçu : jeton REINITIALISATION
     * valable 1 heure et à usage unique. Les sessions ouvertes sont fermées
     * (jetons de renouvellement invalidés).
     * Pas de @Transactional : le calcul BCrypt se fait entre deux transactions courtes.
     */
    public MessageReponse reinitialiser(MotDePasseRequete requete) {
        // 1. Lien consommé et compte vérifié
        Long id = transaction.execute(statut -> {
            Utilisateur utilisateur = serviceJeton.consommerJeton(requete.jeton(), TypeJeton.REINITIALISATION);
            refuserSiSuspendu(utilisateur);
            return utilisateur.getId();
        });

        // 2. BCrypt, sans connexion à la base
        String empreinte = encodeurMotDePasse.encode(requete.motDePasse());

        // 3. Nouveau mot de passe enregistré, sessions fermées
        transaction.executeWithoutResult(statut -> {
            Utilisateur utilisateur = compteVerrouille(id);
            refuserSiSuspendu(utilisateur);
            changerMotDePasse(utilisateur, empreinte);
            // Lien envoyé par un administrateur avant l'activation : le compte devient actif
            if (utilisateur.getStatut() == StatutCompte.INVITATION_ENVOYEE) {
                activerCompte(utilisateur);
            }
            serviceJeton.invaliderJetons(utilisateur, TypeJeton.REINITIALISATION);
            serviceJeton.invaliderJetons(utilisateur, TypeJeton.RAFRAICHISSEMENT);
        });

        journal.info("Mot de passe réinitialisé : utilisateur id {}", id);
        return new MessageReponse(MESSAGE_NOUVEAU);
    }

    /** Compte relu et verrouillé jusqu'à la fin de la transaction (modification simultanée). */
    private Utilisateur compteVerrouille(Long id) {
        return utilisateurDepot.trouverPourMiseAJour(id)
                .orElseThrow(() -> new AccesRefuseException("Ce compte n'existe plus. Contactez un administrateur."));
    }

    private void envoyerLienReinitialisation(Utilisateur utilisateur) {
        // Un jeton REINITIALISATION pas encore expiré a été créé il y a moins d'une heure
        long demandesRecentes = jetonDepot.countByUtilisateurAndTypeAndDateExpirationAfter(
                utilisateur, TypeJeton.REINITIALISATION, LocalDateTime.now(horloge));
        if (demandesRecentes >= DEMANDES_PAR_HEURE) {
            journal.warn("Mot de passe oublié : limite de {} demandes par heure atteinte pour l'utilisateur id {}",
                    DEMANDES_PAR_HEURE, utilisateur.getId());
            return;
        }
        String jeton = serviceJeton.creerJeton(utilisateur, TypeJeton.REINITIALISATION);
        serviceEmail.envoyerMotDePasseOublie(utilisateur, liensFrontend.reinitialisation(jeton));
        journal.info("Mot de passe oublié : lien envoyé à l'utilisateur id {}", utilisateur.getId());
    }

    private static void refuserSiSuspendu(Utilisateur utilisateur) {
        if (utilisateur.getStatut() == StatutCompte.SUSPENDU_INACTIF) {
            throw new AccesRefuseException("Ce compte est suspendu. Contactez un administrateur.");
        }
    }

    /** Enregistre l'empreinte BCrypt (déjà calculée) et remet à zéro les échecs de connexion. */
    private static void changerMotDePasse(Utilisateur utilisateur, String empreinte) {
        utilisateur.setMotDePasse(empreinte);
        utilisateur.setNombreEchecs(0);
        utilisateur.setDatePremierEchec(null);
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
