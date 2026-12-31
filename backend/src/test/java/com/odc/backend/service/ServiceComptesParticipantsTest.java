package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.ParticipantReponse;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.TypeJeton;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;

/** Règles métier de la gestion des comptes participants (US 01, tâche 1). */
@ExtendWith(MockitoExtension.class)
class ServiceComptesParticipantsTest {

    @Mock
    private UtilisateurDepot utilisateurDepot;
    @Mock
    private ServiceJeton serviceJeton;
    @Mock
    private ServiceEmail serviceEmail;

    private ServiceComptesParticipants service;

    @BeforeEach
    void creerService() {
        service = new ServiceComptesParticipants(utilisateurDepot, serviceJeton, serviceEmail,
                new LiensFrontend("http://localhost:4200"), org.mockito.Mockito.mock(ServiceJournalAdmin.class));
    }

    @Test
    void passeUnCompteInviteAactifSansToucherAuxJetons() {
        Utilisateur awa = participant(StatutCompte.INVITATION_ENVOYEE);
        when(utilisateurDepot.findById(1L)).thenReturn(Optional.of(awa));

        ParticipantReponse reponse = service.changerStatut(1L, StatutCompte.ACTIF);

        assertThat(reponse.statut()).isEqualTo(StatutCompte.ACTIF);
        assertThat(reponse.email()).isEqualTo("awa@exemple.com");
        assertThat(awa.getStatut()).isEqualTo(StatutCompte.ACTIF);
        verifyNoInteractions(serviceJeton, serviceEmail);
    }

    @Test
    void suspendreUnCompteInvalideSesJetonsDeRafraichissement() {
        Utilisateur awa = participant(StatutCompte.ACTIF);
        when(utilisateurDepot.findById(1L)).thenReturn(Optional.of(awa));

        ParticipantReponse reponse = service.changerStatut(1L, StatutCompte.SUSPENDU_INACTIF);

        assertThat(reponse.statut()).isEqualTo(StatutCompte.SUSPENDU_INACTIF);
        assertThat(awa.getStatut()).isEqualTo(StatutCompte.SUSPENDU_INACTIF);
        verify(serviceJeton).invaliderJetons(awa, TypeJeton.RAFRAICHISSEMENT);
        verifyNoInteractions(serviceEmail);
    }

    @Test
    void refuseDeRemettreUnCompteAuStatutInvitationEnvoyee() {
        assertThatThrownBy(() -> service.changerStatut(1L, StatutCompte.INVITATION_ENVOYEE))
                .isInstanceOf(RequeteInvalideException.class)
                .hasMessageContaining("ACTIF ou SUSPENDU_INACTIF");

        verifyNoInteractions(utilisateurDepot, serviceJeton, serviceEmail);
    }

    @Test
    void statutDUnParticipantInconnuRenvoie404() {
        when(utilisateurDepot.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.changerStatut(99L, StatutCompte.ACTIF))
                .isInstanceOf(RessourceIntrouvableException.class)
                .hasMessage("Participant introuvable.");
        verifyNoInteractions(serviceJeton, serviceEmail);
    }

    @Test
    void unAdministrateurNestPasUnParticipant() {
        Utilisateur admin = new Utilisateur("Traoré", "ODC", "admin@odc.bf", Role.ADMIN, StatutCompte.ACTIF);
        when(utilisateurDepot.findById(5L)).thenReturn(Optional.of(admin));

        assertThatThrownBy(() -> service.changerStatut(5L, StatutCompte.SUSPENDU_INACTIF))
                .isInstanceOf(RessourceIntrouvableException.class);
        verifyNoInteractions(serviceJeton, serviceEmail);
    }

    @Test
    void reinitialisationEnvoieUnLienAUsageUniqueAuParticipant() {
        Utilisateur awa = participant(StatutCompte.ACTIF);
        when(utilisateurDepot.findById(1L)).thenReturn(Optional.of(awa));
        when(serviceJeton.creerJeton(awa, TypeJeton.REINITIALISATION)).thenReturn("jeton-reset");

        service.reinitialiserMotDePasse(1L);

        InOrder ordre = inOrder(serviceJeton);
        ordre.verify(serviceJeton).invaliderJetons(awa, TypeJeton.REINITIALISATION);
        ordre.verify(serviceJeton).creerJeton(awa, TypeJeton.REINITIALISATION);

        ArgumentCaptor<String> lien = ArgumentCaptor.forClass(String.class);
        verify(serviceEmail).envoyerReinitialisationParAdministrateur(eq(awa), lien.capture());
        assertThat(lien.getValue())
                .isEqualTo("http://localhost:4200/nouveau-mot-de-passe?token=jeton-reset");
    }

    @Test
    void reinitialisationDUnParticipantInconnuRenvoie404() {
        when(utilisateurDepot.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.reinitialiserMotDePasse(99L))
                .isInstanceOf(RessourceIntrouvableException.class);
        verifyNoInteractions(serviceJeton, serviceEmail);
    }

    @Test
    void renvoiInvitationInvalideLesAnciensJetonsEtEnvoieUnNouveauLien() {
        Utilisateur awa = participant(StatutCompte.INVITATION_ENVOYEE);
        when(utilisateurDepot.findById(1L)).thenReturn(Optional.of(awa));
        when(serviceJeton.creerJeton(awa, TypeJeton.ACTIVATION)).thenReturn("jeton-activation");

        service.renvoyerInvitation(1L);

        InOrder ordre = inOrder(serviceJeton);
        ordre.verify(serviceJeton).invaliderJetons(awa, TypeJeton.ACTIVATION);
        ordre.verify(serviceJeton).creerJeton(awa, TypeJeton.ACTIVATION);

        ArgumentCaptor<String> lien = ArgumentCaptor.forClass(String.class);
        verify(serviceEmail).envoyerInvitation(eq(awa), lien.capture());
        assertThat(lien.getValue()).isEqualTo("http://localhost:4200/activation?token=jeton-activation");
    }

    @Test
    void renvoiInvitationRefuseSiLeCompteEstDejaActif() {
        Utilisateur awa = participant(StatutCompte.ACTIF);
        when(utilisateurDepot.findById(1L)).thenReturn(Optional.of(awa));

        assertThatThrownBy(() -> service.renvoyerInvitation(1L))
                .isInstanceOf(ConflitException.class)
                .hasMessageContaining("en attente d'activation");
        verifyNoInteractions(serviceJeton, serviceEmail);
    }

    @Test
    void renvoiInvitationRefuseSiLeCompteEstSuspendu() {
        Utilisateur awa = participant(StatutCompte.SUSPENDU_INACTIF);
        when(utilisateurDepot.findById(1L)).thenReturn(Optional.of(awa));

        assertThatThrownBy(() -> service.renvoyerInvitation(1L))
                .isInstanceOf(ConflitException.class);
        verifyNoInteractions(serviceJeton, serviceEmail);
    }

    @Test
    void renvoiInvitationDUnParticipantInconnuRenvoie404() {
        when(utilisateurDepot.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.renvoyerInvitation(99L))
                .isInstanceOf(RessourceIntrouvableException.class);
        verifyNoInteractions(serviceJeton, serviceEmail);
    }

    private Utilisateur participant(StatutCompte statut) {
        return new Utilisateur("Kaboré", "Awa", "awa@exemple.com", Role.PARTICIPANT, statut);
    }
}
