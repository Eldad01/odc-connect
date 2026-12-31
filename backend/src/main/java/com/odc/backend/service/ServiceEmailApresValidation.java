package com.odc.backend.service;

import org.hibernate.Hibernate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.odc.backend.entite.Offre;
import com.odc.backend.entite.PeriodeParcours;
import com.odc.backend.entite.Utilisateur;

/**
 * ServiceEmail reçu par toute l'application (lot 11 ter). Il ne change ni le
 * contenu ni la façon d'envoyer : il décale seulement le moment de l'envoi.
 * <ul>
 * <li>Dans une transaction : toutes les données de l'e-mail sont lues tout de
 * suite (adresse, prénom, offre, formation…), puis l'envoi part en
 * arrière-plan seulement après la validation en base. Transaction annulée :
 * aucun e-mail.</li>
 * <li>Sans transaction : envoi immédiat, comme avant.</li>
 * <li>Une panne d'envoi après la validation est notée dans les journaux (type
 * de l'erreur seulement) et n'annule jamais l'action.</li>
 * </ul>
 */
@Service("serviceEmail")
@Primary
public class ServiceEmailApresValidation implements ServiceEmail {

    private static final Logger journal = LoggerFactory.getLogger(ServiceEmailApresValidation.class);

    private final ServiceEmail direct;
    private final TaskExecutor executeur;

    public ServiceEmailApresValidation(@EnvoiDirect ServiceEmail direct,
            @Qualifier("applicationTaskExecutor") TaskExecutor executeur) {
        this.direct = direct;
        this.executeur = executeur;
    }

    @Override
    public void envoyerInvitation(Utilisateur participant, String lienActivation) {
        envoyer("invitation", () -> direct.envoyerInvitation(participant, lienActivation), participant);
    }

    @Override
    public void envoyerReinitialisationParAdministrateur(Utilisateur participant, String lienReinitialisation) {
        envoyer("réinitialisation (administrateur)",
                () -> direct.envoyerReinitialisationParAdministrateur(participant, lienReinitialisation), participant);
    }

    @Override
    public void envoyerMotDePasseOublie(Utilisateur utilisateur, String lienReinitialisation) {
        envoyer("mot de passe oublié", () -> direct.envoyerMotDePasseOublie(utilisateur, lienReinitialisation),
                utilisateur);
    }

    @Override
    public void envoyerNouvelleOffre(Utilisateur participant, Offre offre) {
        envoyer("nouvelle offre", () -> direct.envoyerNouvelleOffre(participant, offre), participant, offre);
    }

    @Override
    public void envoyerRappel(Utilisateur participant, Offre offre) {
        envoyer("rappel d'offre", () -> direct.envoyerRappel(participant, offre), participant, offre);
    }

    @Override
    public void reponseVerification(Utilisateur participant, PeriodeParcours periode) {
        if (transactionEnCours()) {
            Hibernate.initialize(periode);
            Hibernate.initialize(periode.getParcours());
            Hibernate.initialize(periode.getParcours().getFormation());
        }
        envoyer("résultat de vérification", () -> direct.reponseVerification(participant, periode), participant);
    }

    private void envoyer(String type, Runnable envoi, Object... donnees) {
        if (!transactionEnCours()) {
            envoi.run();
            return;
        }
        // Lu maintenant, pendant que la transaction est ouverte : rien n'est chargé après la validation.
        for (Object donnee : donnees) {
            Hibernate.initialize(donnee);
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    executeur.execute(() -> envoyerSansErreur(type, envoi));
                } catch (RuntimeException e) {
                    journal.warn("E-mail « {} » non envoyé : file d'envoi indisponible ({})", type,
                            e.getClass().getSimpleName());
                }
            }
        });
    }

    private static void envoyerSansErreur(String type, Runnable envoi) {
        try {
            envoi.run();
        } catch (RuntimeException e) {
            journal.warn("E-mail « {} » non envoyé après la validation ({})", type, e.getClass().getSimpleName());
        }
    }

    private static boolean transactionEnCours() {
        return TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive();
    }
}
