package com.odc.backend.service;

import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Écoute les événements internes de la communauté et crée les notifications
 * (lot 9), APRÈS la validation de l'action en base, en arrière-plan et dans une
 * transaction séparée (ServiceNotificationsCommunaute). Une erreur est écrite
 * dans le journal (type d'événement et nature de l'erreur, sans donnée
 * personnelle) et n'annule jamais l'action de l'utilisateur.
 */
@Component
public class EcouteurNotificationsCommunaute {

    private static final Logger journal = LoggerFactory.getLogger(EcouteurNotificationsCommunaute.class);

    private final ServiceNotificationsCommunaute notifications;

    public EcouteurNotificationsCommunaute(ServiceNotificationsCommunaute notifications) {
        this.notifications = notifications;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void publicationCreee(PublicationCreee evenement) {
        executer("PublicationCreee", () -> notifications.publicationCreee(evenement));
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void commentaireAjoute(CommentaireAjoute evenement) {
        executer("CommentaireAjoute", () -> notifications.commentaireAjoute(evenement));
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void mentionAjoutee(MentionAjoutee evenement) {
        executer("MentionAjoutee", () -> notifications.mentionAjoutee(evenement));
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void evenementCree(EvenementCree evenement) {
        executer("EvenementCree", () -> notifications.evenementCree(evenement));
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void inscriptionConfirmee(InscriptionEvenementConfirmee evenement) {
        executer("InscriptionEvenementConfirmee", () -> notifications.inscriptionConfirmee(evenement));
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void evenementModifie(EvenementModifie evenement) {
        executer("EvenementModifie", () -> notifications.evenementModifie(evenement));
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void evenementSupprime(EvenementSupprime evenement) {
        executer("EvenementSupprime", () -> notifications.evenementSupprime(evenement));
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void signalementTraite(SignalementTraite evenement) {
        executer("SignalementTraite", () -> notifications.signalementTraite(evenement));
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void adhesionTraitee(DemandeAdhesionTraitee evenement) {
        executer("DemandeAdhesionTraitee", () -> notifications.adhesionTraitee(evenement));
    }

    private void executer(String nom, Supplier<Integer> creation) {
        try {
            creation.get();
        } catch (RuntimeException e) {
            journal.warn("Notifications non créées après {} : {}", nom, e.getClass().getSimpleName());
        }
    }
}
