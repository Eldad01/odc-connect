package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;

/** Moment de l'envoi des e-mails, sans base : transaction simulée avec ses synchronisations. */
class ServiceEmailApresValidationTest {

    private final ServiceEmail direct = mock(ServiceEmail.class);
    private final ServiceEmailApresValidation service = new ServiceEmailApresValidation(direct,
            new SyncTaskExecutor());
    private final Utilisateur awa = new Utilisateur("Kaboré", "Awa", "awa@exemple.com", Role.PARTICIPANT,
            StatutCompte.ACTIF);

    @AfterEach
    void fermerLaTransaction() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        TransactionSynchronizationManager.setActualTransactionActive(false);
    }

    @Test
    void sansTransactionLEnvoiPartToutDeSuite() {
        service.envoyerInvitation(awa, "lien");

        verify(direct).envoyerInvitation(awa, "lien");
    }

    @Test
    void dansUneTransactionLEnvoiAttendLaValidation() {
        ouvrirUneTransaction();

        service.envoyerInvitation(awa, "lien");
        verifyNoInteractions(direct);

        valider();
        verify(direct).envoyerInvitation(awa, "lien");
    }

    @Test
    void transactionAnnuleeAucunEnvoi() {
        ouvrirUneTransaction();

        service.envoyerMotDePasseOublie(awa, "lien");
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(synchro -> synchro.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

        verifyNoInteractions(direct);
    }

    @Test
    void unePanneDEnvoiApresLaValidationNeRemontePas() {
        doThrow(new IllegalStateException("SMTP en panne")).when(direct).envoyerInvitation(any(), any());
        ouvrirUneTransaction();
        service.envoyerInvitation(awa, "lien");

        assertThatCode(this::valider).doesNotThrowAnyException();
    }

    private static void ouvrirUneTransaction() {
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
    }

    private void valider() {
        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
    }
}
