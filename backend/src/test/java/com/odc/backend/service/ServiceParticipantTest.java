package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.ParcoursDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.ParticipantCreationRequete;
import com.odc.backend.dto.ParticipantReponse;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Parcours;
import com.odc.backend.entite.PeriodeParcours;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.StatutParcours;
import com.odc.backend.entite.StatutVerification;
import com.odc.backend.entite.TypeJeton;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RessourceIntrouvableException;
import com.odc.backend.service.ServiceParticipant.ResultatInscription;

/** Règles métier de l'inscription d'un participant avec parcours et période (US 01, V2). */
@ExtendWith(MockitoExtension.class)
class ServiceParticipantTest {

    @Mock
    private UtilisateurDepot utilisateurDepot;
    @Mock
    private FormationDepot formationDepot;
    @Mock
    private ParcoursDepot parcoursDepot;
    @Mock
    private ServiceJeton serviceJeton;
    @Mock
    private ServiceEmail serviceEmail;

    private ServiceParticipant service;

    @BeforeEach
    void creerService() {
        service = new ServiceParticipant(utilisateurDepot, formationDepot, parcoursDepot, serviceJeton,
                serviceEmail, new LiensFrontend("http://localhost:4200"), org.mockito.Mockito.mock(ServiceJournalAdmin.class));
    }

    @Test
    void creeUnCompteAvecUnParcoursEtUnePremierePeriodeValidee() {
        Formation formation = formation(10L, "Développement web");
        when(formationDepot.findById(10L)).thenReturn(Optional.of(formation));
        when(utilisateurDepot.findByEmailIgnoreCase("awa@exemple.com")).thenReturn(Optional.empty());
        when(utilisateurDepot.save(any(Utilisateur.class))).thenAnswer(appel -> appel.getArgument(0));
        when(serviceJeton.creerJeton(any(Utilisateur.class), eq(TypeJeton.ACTIVATION))).thenReturn("jeton-activation");

        ResultatInscription resultat = service.inscrire(
                new ParticipantCreationRequete(" Kaboré ", " Awa ", " Awa@Exemple.COM ", 10L, StatutParcours.TERMINEE));

        assertThat(resultat.nouveauCompte()).isTrue();
        ParticipantReponse reponse = resultat.participant();
        assertThat(reponse.nom()).isEqualTo("Kaboré");
        assertThat(reponse.prenom()).isEqualTo("Awa");
        assertThat(reponse.email()).isEqualTo("awa@exemple.com");
        assertThat(reponse.statut()).isEqualTo(StatutCompte.INVITATION_ENVOYEE);

        ArgumentCaptor<Utilisateur> utilisateur = ArgumentCaptor.forClass(Utilisateur.class);
        verify(utilisateurDepot).save(utilisateur.capture());
        assertThat(utilisateur.getValue().getRole()).isEqualTo(Role.PARTICIPANT);

        ArgumentCaptor<Parcours> parcours = ArgumentCaptor.forClass(Parcours.class);
        verify(parcoursDepot).save(parcours.capture());
        assertThat(parcours.getValue().getFormation()).isSameAs(formation);
        assertThat(parcours.getValue().getParticipant()).isSameAs(utilisateur.getValue());
        assertThat(parcours.getValue().getPeriodes()).hasSize(1);

        PeriodeParcours periode = parcours.getValue().getPeriodes().get(0);
        assertThat(periode.getStatut()).isEqualTo(StatutParcours.TERMINEE);
        assertThat(periode.getVerification()).isEqualTo(StatutVerification.VALIDE);
        assertThat(periode.getDateDebut()).isNull();
        assertThat(periode.getDateFin()).isNull();
        assertThat(periode.isCertificatObtenu()).isFalse();

        verify(serviceJeton).creerJeton(utilisateur.getValue(), TypeJeton.ACTIVATION);
        ArgumentCaptor<String> lien = ArgumentCaptor.forClass(String.class);
        verify(serviceEmail).envoyerInvitation(eq(utilisateur.getValue()), lien.capture());
        assertThat(lien.getValue()).isEqualTo("http://localhost:4200/activation?token=jeton-activation");
    }

    @Test
    void adresseConnueDansUneNouvelleFormationRecoitSeulementUnParcours() {
        Formation formation = formation(10L, "Développement web");
        Utilisateur existant = avecId(new Utilisateur("Kaboré", "Awa", "awa@exemple.com", Role.PARTICIPANT,
                StatutCompte.ACTIF), 1L);
        when(formationDepot.findById(10L)).thenReturn(Optional.of(formation));
        when(utilisateurDepot.findByEmailIgnoreCase("awa@exemple.com")).thenReturn(Optional.of(existant));
        when(parcoursDepot.existsByParticipantIdAndFormationId(1L, 10L)).thenReturn(false);

        ResultatInscription resultat = service.inscrire(
                new ParticipantCreationRequete("Kaboré", "Awa", "awa@exemple.com", 10L, StatutParcours.EN_COURS));

        assertThat(resultat.nouveauCompte()).isFalse();
        assertThat(resultat.participant().statut()).isEqualTo(StatutCompte.ACTIF);
        verify(utilisateurDepot, never()).save(any());
        verifyNoInteractions(serviceJeton, serviceEmail);

        ArgumentCaptor<Parcours> parcours = ArgumentCaptor.forClass(Parcours.class);
        verify(parcoursDepot).save(parcours.capture());
        assertThat(parcours.getValue().getParticipant()).isSameAs(existant);
        assertThat(parcours.getValue().getPeriodes()).hasSize(1);
        assertThat(parcours.getValue().getPeriodes().get(0).getStatut()).isEqualTo(StatutParcours.EN_COURS);
        assertThat(parcours.getValue().getPeriodes().get(0).getVerification())
                .isEqualTo(StatutVerification.VALIDE);
    }

    @Test
    void refuseUneAdresseDejaInscriteDansLaMemeFormation() {
        Formation formation = formation(10L, "Développement web");
        Utilisateur existant = avecId(new Utilisateur("Kaboré", "Awa", "awa@exemple.com", Role.PARTICIPANT,
                StatutCompte.ACTIF), 1L);
        when(formationDepot.findById(10L)).thenReturn(Optional.of(formation));
        when(utilisateurDepot.findByEmailIgnoreCase("awa@exemple.com")).thenReturn(Optional.of(existant));
        when(parcoursDepot.existsByParticipantIdAndFormationId(1L, 10L)).thenReturn(true);

        assertThatThrownBy(() -> service.inscrire(
                new ParticipantCreationRequete("Kaboré", "Awa", "awa@exemple.com", 10L, StatutParcours.TERMINEE)))
                .isInstanceOf(ConflitException.class)
                .hasMessageContaining("déjà inscrit dans cette formation");

        verify(parcoursDepot, never()).save(any());
        verifyNoInteractions(serviceJeton, serviceEmail);
    }

    @Test
    void refuseLAdresseDUnCompteAdministrateur() {
        Formation formation = formation(10L, "Développement web");
        Utilisateur admin = new Utilisateur("Traoré", "ODC", "admin@odc.bf", Role.ADMIN, StatutCompte.ACTIF);
        when(formationDepot.findById(10L)).thenReturn(Optional.of(formation));
        when(utilisateurDepot.findByEmailIgnoreCase("admin@odc.bf")).thenReturn(Optional.of(admin));

        assertThatThrownBy(() -> service.inscrire(
                new ParticipantCreationRequete("Traoré", "ODC", "admin@odc.bf", 10L, StatutParcours.TERMINEE)))
                .isInstanceOf(ConflitException.class)
                .hasMessageContaining("compte administrateur");

        verify(parcoursDepot, never()).save(any());
        verifyNoInteractions(serviceJeton, serviceEmail);
    }

    @Test
    void formationInconnueRenvoie404() {
        when(formationDepot.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.inscrire(
                new ParticipantCreationRequete("Kaboré", "Awa", "awa@exemple.com", 99L, StatutParcours.TERMINEE)))
                .isInstanceOf(RessourceIntrouvableException.class)
                .hasMessage("Formation introuvable.");

        verifyNoInteractions(utilisateurDepot, parcoursDepot, serviceJeton, serviceEmail);
    }

    private Formation formation(Long id, String intitule) {
        return avecId(new Formation(intitule), id);
    }

    private static <T> T avecId(T entite, Long id) {
        org.springframework.test.util.ReflectionTestUtils.setField(entite, "id", id);
        return entite;
    }
}
