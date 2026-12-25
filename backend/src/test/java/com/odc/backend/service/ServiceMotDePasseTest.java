package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

import com.odc.backend.depot.JetonDepot;
import com.odc.backend.depot.ParametresNotificationDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.MotDePasseRequete;
import com.odc.backend.entite.ParametresNotification;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.TypeJeton;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.AccesRefuseException;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.LienExpireException;

/** Tests unitaires de la création du mot de passe : activation (tâche 4) et mot de passe oublié (tâche 5). */
@ExtendWith(MockitoExtension.class)
class ServiceMotDePasseTest {

    private static final Clock HORLOGE = Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);
    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2026, 12, 1, 10, 0);

    @Mock
    private ServiceJeton serviceJeton;
    @Mock
    private PasswordEncoder encodeur;
    @Mock
    private ParametresNotificationDepot parametresNotificationDepot;
    @Mock
    private UtilisateurDepot utilisateurDepot;
    @Mock
    private JetonDepot jetonDepot;
    @Mock
    private ServiceEmail serviceEmail;
    /** Les transactions courtes autour du calcul BCrypt n'ont pas de base ici : gestionnaire simulé. */
    @Mock
    private PlatformTransactionManager gestionnaireTransactions;

    private ServiceMotDePasse service;
    /** Compte renvoyé par la relecture verrouillée, après le calcul BCrypt. */
    private Utilisateur dernierParticipant;

    @BeforeEach
    void preparer() {
        service = new ServiceMotDePasse(serviceJeton, encodeur, parametresNotificationDepot, utilisateurDepot,
                jetonDepot, serviceEmail, new LiensFrontend("http://localhost:4200"), HORLOGE,
                gestionnaireTransactions);
        lenient().when(utilisateurDepot.trouverPourMiseAJour(10L))
                .thenAnswer(appel -> Optional.ofNullable(dernierParticipant));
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

    // ---------- Mot de passe oublié ----------

    @Test
    void unCompteActifRecoitUnLienDeReinitialisation() {
        Utilisateur awa = participant(StatutCompte.ACTIF);
        when(utilisateurDepot.findByEmailIgnoreCase("awa@exemple.com")).thenReturn(Optional.of(awa));
        when(jetonDepot.countByUtilisateurAndTypeAndDateExpirationAfter(awa, TypeJeton.REINITIALISATION, MAINTENANT))
                .thenReturn(0L);
        when(serviceJeton.creerJeton(awa, TypeJeton.REINITIALISATION)).thenReturn("jeton-123");

        String message = service.demanderReinitialisation(" awa@exemple.com ").message();

        assertThat(message).isEqualTo(ServiceMotDePasse.MESSAGE_DEMANDE);
        verify(serviceEmail).envoyerMotDePasseOublie(awa, "http://localhost:4200/nouveau-mot-de-passe?token=jeton-123");
    }

    @Test
    void uneAdresseInconnueRecoitLaMemeReponseSansEmail() {
        when(utilisateurDepot.findByEmailIgnoreCase("inconnu@exemple.com")).thenReturn(Optional.empty());

        String message = service.demanderReinitialisation("inconnu@exemple.com").message();

        assertThat(message).isEqualTo(ServiceMotDePasse.MESSAGE_DEMANDE);
        verifyNoInteractions(serviceJeton, serviceEmail);
    }

    @Test
    void unCompteNonActifRecoitLaMemeReponseSansEmail() {
        when(utilisateurDepot.findByEmailIgnoreCase("awa@exemple.com"))
                .thenReturn(Optional.of(participant(StatutCompte.INVITATION_ENVOYEE)));

        assertThat(service.demanderReinitialisation("awa@exemple.com").message())
                .isEqualTo(ServiceMotDePasse.MESSAGE_DEMANDE);
        verifyNoInteractions(serviceJeton, serviceEmail);
    }

    @Test
    void auDelaDe3DemandesDansLHeureRienNEstEnvoye() {
        Utilisateur awa = participant(StatutCompte.ACTIF);
        when(utilisateurDepot.findByEmailIgnoreCase("awa@exemple.com")).thenReturn(Optional.of(awa));
        when(jetonDepot.countByUtilisateurAndTypeAndDateExpirationAfter(awa, TypeJeton.REINITIALISATION, MAINTENANT))
                .thenReturn(3L);

        assertThat(service.demanderReinitialisation("awa@exemple.com").message())
                .isEqualTo(ServiceMotDePasse.MESSAGE_DEMANDE);
        verifyNoInteractions(serviceJeton, serviceEmail);
    }

    @Test
    void leNouveauMotDePasseEstHacheEtLesSessionsSontFermees() {
        Utilisateur awa = participant(StatutCompte.ACTIF);
        awa.setNombreEchecs(4);
        when(serviceJeton.consommerJeton("lien", TypeJeton.REINITIALISATION)).thenReturn(awa);
        when(encodeur.encode("NouveauMotDePasse")).thenReturn("$2a$12$nouvelle");

        String message = service.reinitialiser(new MotDePasseRequete("lien", "NouveauMotDePasse")).message();

        assertThat(message).isEqualTo(ServiceMotDePasse.MESSAGE_NOUVEAU);
        assertThat(awa.getMotDePasse()).isEqualTo("$2a$12$nouvelle");
        assertThat(awa.getNombreEchecs()).isZero();
        verify(serviceJeton).invaliderJetons(awa, TypeJeton.RAFRAICHISSEMENT);
        verify(serviceJeton).invaliderJetons(awa, TypeJeton.REINITIALISATION);
    }

    @Test
    void unLienEnvoyeAvantLActivationActiveLeCompte() {
        Utilisateur awa = participant(StatutCompte.INVITATION_ENVOYEE);
        when(serviceJeton.consommerJeton("lien", TypeJeton.REINITIALISATION)).thenReturn(awa);

        service.reinitialiser(new MotDePasseRequete("lien", "NouveauMotDePasse"));

        assertThat(awa.getStatut()).isEqualTo(StatutCompte.ACTIF);
        verify(parametresNotificationDepot).save(any());
    }

    @Test
    void unCompteSuspenduNePeutPasChangerSonMotDePasse() {
        when(serviceJeton.consommerJeton("lien", TypeJeton.REINITIALISATION))
                .thenReturn(participant(StatutCompte.SUSPENDU_INACTIF));

        assertThatThrownBy(() -> service.reinitialiser(new MotDePasseRequete("lien", "NouveauMotDePasse")))
                .isInstanceOf(AccesRefuseException.class);
        verify(encodeur, never()).encode(any());
    }

    private Utilisateur participant(StatutCompte statut) {
        Utilisateur awa = new Utilisateur("Kaboré", "Awa", "awa@exemple.com", Role.PARTICIPANT, statut);
        ReflectionTestUtils.setField(awa, "id", 10L);
        dernierParticipant = awa;
        return awa;
    }
}
