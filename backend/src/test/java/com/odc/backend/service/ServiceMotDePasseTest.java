package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import com.odc.backend.depot.ParametresNotificationDepot;
import com.odc.backend.dto.MotDePasseRequete;
import com.odc.backend.entite.ParametresNotification;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.TypeJeton;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.AccesRefuseException;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.LienExpireException;

/** Tests unitaires de la création du mot de passe : activation (tâche 4). */
@ExtendWith(MockitoExtension.class)
class ServiceMotDePasseTest {

    @Mock
    private ServiceJeton serviceJeton;
    @Mock
    private PasswordEncoder encodeur;
    @Mock
    private ParametresNotificationDepot parametresNotificationDepot;

    private ServiceMotDePasse service;

    @BeforeEach
    void preparer() {
        service = new ServiceMotDePasse(serviceJeton, encodeur, parametresNotificationDepot);
    }

    @Test
    void lActivationHacheLeMotDePasseActiveLeCompteEtCreeLesParametres() {
        Utilisateur awa = participant(StatutCompte.INVITATION_ENVOYEE);
        awa.setNombreEchecs(3);
        awa.setBloqueJusqua(LocalDateTime.now().plusMinutes(5));
        when(serviceJeton.consommerJeton("lien", TypeJeton.ACTIVATION)).thenReturn(awa);
        when(encodeur.encode("MotDePasse2026")).thenReturn("$2a$12$empreinte");

        String message = service.activer(new MotDePasseRequete("lien", "MotDePasse2026")).message();

        assertThat(message).isEqualTo(ServiceMotDePasse.MESSAGE_ACTIVATION);
        assertThat(awa.getStatut()).isEqualTo(StatutCompte.ACTIF);
        assertThat(awa.getMotDePasse()).isEqualTo("$2a$12$empreinte");
        assertThat(awa.getNombreEchecs()).isZero();
        assertThat(awa.getBloqueJusqua()).isNull();
        ArgumentCaptor<ParametresNotification> parametres = ArgumentCaptor.forClass(ParametresNotification.class);
        verify(parametresNotificationDepot).save(parametres.capture());
        assertThat(parametres.getValue().isNotificationsActives()).isTrue();
        assertThat(parametres.getValue().isRappelsActifs()).isTrue();
        verify(serviceJeton).invaliderJetons(awa, TypeJeton.ACTIVATION);
    }

    @Test
    void lesParametresDejaPresentsNeSontPasRecrees() {
        Utilisateur awa = participant(StatutCompte.INVITATION_ENVOYEE);
        when(serviceJeton.consommerJeton("lien", TypeJeton.ACTIVATION)).thenReturn(awa);
        when(parametresNotificationDepot.existsById(10L)).thenReturn(true);

        service.activer(new MotDePasseRequete("lien", "MotDePasse2026"));

        verify(parametresNotificationDepot, never()).save(any());
    }

    @Test
    void unLienExpireEstRefuseSansToucherAuCompte() {
        when(serviceJeton.consommerJeton("vieux", TypeJeton.ACTIVATION))
                .thenThrow(new LienExpireException("expiré"));

        assertThatThrownBy(() -> service.activer(new MotDePasseRequete("vieux", "MotDePasse2026")))
                .isInstanceOf(LienExpireException.class);
        verify(encodeur, never()).encode(any());
    }

    @Test
    void unCompteDejaActifDonne409() {
        when(serviceJeton.consommerJeton("lien", TypeJeton.ACTIVATION)).thenReturn(participant(StatutCompte.ACTIF));

        assertThatThrownBy(() -> service.activer(new MotDePasseRequete("lien", "MotDePasse2026")))
                .isInstanceOf(ConflitException.class);
    }

    @Test
    void unCompteSuspenduDonne403() {
        when(serviceJeton.consommerJeton("lien", TypeJeton.ACTIVATION))
                .thenReturn(participant(StatutCompte.SUSPENDU_INACTIF));

        assertThatThrownBy(() -> service.activer(new MotDePasseRequete("lien", "MotDePasse2026")))
                .isInstanceOf(AccesRefuseException.class);
    }

    private static Utilisateur participant(StatutCompte statut) {
        Utilisateur awa = new Utilisateur("Kaboré", "Awa", "awa@exemple.com", Role.PARTICIPANT, statut);
        ReflectionTestUtils.setField(awa, "id", 10L);
        return awa;
    }
}
