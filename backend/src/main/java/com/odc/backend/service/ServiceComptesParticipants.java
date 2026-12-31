package com.odc.backend.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.convertisseur.ParticipantConvertisseur;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.ParticipantReponse;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.TypeJeton;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;
import com.odc.backend.entite.ActionAdmin;
import com.odc.backend.entite.TypeCibleJournal;

/**
 * Gestion des comptes participants par l'administrateur (US 01) :
 * changement de statut, réinitialisation du mot de passe et renvoi de
 * l'invitation.
 */
@Service
public class ServiceComptesParticipants {

    private static final Logger journal = LoggerFactory.getLogger(ServiceComptesParticipants.class);

    private final UtilisateurDepot utilisateurDepot;
    private final ServiceJeton serviceJeton;
    private final ServiceEmail serviceEmail;
    private final LiensFrontend liensFrontend;
    private final ServiceJournalAdmin serviceJournal;

    public ServiceComptesParticipants(UtilisateurDepot utilisateurDepot,
            ServiceJeton serviceJeton,
            ServiceEmail serviceEmail,
            LiensFrontend liensFrontend,
            ServiceJournalAdmin serviceJournal) {
        this.serviceJournal = serviceJournal;
        this.utilisateurDepot = utilisateurDepot;
        this.serviceJeton = serviceJeton;
        this.serviceEmail = serviceEmail;
        this.liensFrontend = liensFrontend;
    }

    /**
     * Passe un participant à ACTIF ou SUSPENDU_INACTIF. À la suspension, ses
     * jetons de renouvellement sont invalidés (déconnexion forcée).
     */
    @Transactional
    public ParticipantReponse changerStatut(Long id, StatutCompte nouveauStatut) {
        if (nouveauStatut != StatutCompte.ACTIF && nouveauStatut != StatutCompte.SUSPENDU_INACTIF) {
            throw new RequeteInvalideException("Le statut d'un participant doit être ACTIF ou SUSPENDU_INACTIF.");
        }

        Utilisateur participant = trouverParticipant(id);
        participant.setStatut(nouveauStatut);
        if (nouveauStatut == StatutCompte.SUSPENDU_INACTIF) {
            serviceJeton.invaliderJetons(participant, TypeJeton.RAFRAICHISSEMENT);
        }

        journal.info("Statut du participant id {} changé en {}", id, nouveauStatut);
        serviceJournal.tracer(nouveauStatut == StatutCompte.ACTIF ? ActionAdmin.COMPTE_REACTIVE : ActionAdmin.COMPTE_SUSPENDU,
                TypeCibleJournal.UTILISATEUR, id);
        return ParticipantConvertisseur.versReponse(participant);
    }

    /** Envoie au participant un lien de réinitialisation de son mot de passe. */
    @Transactional
    public void reinitialiserMotDePasse(Long id) {
        Utilisateur participant = trouverParticipant(id);

        serviceJeton.invaliderJetons(participant, TypeJeton.REINITIALISATION);
        String jeton = serviceJeton.creerJeton(participant, TypeJeton.REINITIALISATION);
        serviceEmail.envoyerReinitialisationParAdministrateur(participant,
                liensFrontend.reinitialisation(jeton));

        journal.info("Réinitialisation du mot de passe demandée pour le participant id {}", id);
        serviceJournal.tracer(ActionAdmin.MOT_DE_PASSE_REINITIALISE, TypeCibleJournal.UTILISATEUR, id);
    }

    /**
     * Renvoie l'invitation d'un compte encore au statut INVITATION_ENVOYEE
     * (point P 2 : lien d'activation expiré) : les anciens jetons d'activation
     * sont invalidés et un nouveau lien est envoyé.
     */
    @Transactional
    public void renvoyerInvitation(Long id) {
        Utilisateur participant = trouverParticipant(id);

        if (participant.getStatut() != StatutCompte.INVITATION_ENVOYEE) {
            throw new ConflitException(
                    "Impossible de renvoyer l'invitation : le compte n'est pas en attente d'activation.");
        }

        serviceJeton.invaliderJetons(participant, TypeJeton.ACTIVATION);
        String jeton = serviceJeton.creerJeton(participant, TypeJeton.ACTIVATION);
        serviceEmail.envoyerInvitation(participant, liensFrontend.activation(jeton));

        journal.info("Invitation renvoyée au participant id {}", id);
        serviceJournal.tracer(ActionAdmin.INVITATION_RENVOYEE, TypeCibleJournal.UTILISATEUR, id);
    }

    /** Retrouve un participant ; un administrateur ou un identifiant inconnu donne 404. */
    private Utilisateur trouverParticipant(Long id) {
        Utilisateur utilisateur = utilisateurDepot.findById(id)
                .orElseThrow(() -> new RessourceIntrouvableException("Participant introuvable."));
        if (utilisateur.getRole() != Role.PARTICIPANT) {
            throw new RessourceIntrouvableException("Participant introuvable.");
        }
        return utilisateur;
    }
}
