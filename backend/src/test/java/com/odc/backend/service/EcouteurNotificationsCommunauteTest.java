package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

/** Une erreur pendant la création des notifications est absorbée : l'action de l'utilisateur n'est jamais touchée. */
class EcouteurNotificationsCommunauteTest {

    @Test
    void uneErreurDeNotificationNeRemontePas() {
        ServiceNotificationsCommunaute notifications = mock(ServiceNotificationsCommunaute.class);
        when(notifications.commentaireAjoute(any())).thenThrow(new IllegalStateException("base indisponible"));
        EcouteurNotificationsCommunaute ecouteur = new EcouteurNotificationsCommunaute(notifications);

        assertThatCode(() -> ecouteur.commentaireAjoute(new CommentaireAjoute(1L, 2L, 3L, null)))
                .doesNotThrowAnyException();
        verify(notifications).commentaireAjoute(any());
    }
}
