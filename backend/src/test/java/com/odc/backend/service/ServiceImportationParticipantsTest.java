package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.multipart.MultipartFile;

import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.ParcoursDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.LigneParticipantRefusee;
import com.odc.backend.dto.LigneParticipantValide;
import com.odc.backend.dto.ResultatImportationParticipants;
import com.odc.backend.dto.ResultatLectureParticipants;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Parcours;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.StatutParcours;
import com.odc.backend.entite.TypeJeton;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.service.EcritureLotsParticipants.NouveauCompte;
import com.odc.backend.service.EcritureLotsParticipants.NouveauParcours;

/** Règles de l'importation des participants (US 01, tâche 3), sans base de données. */
@ExtendWith(MockitoExtension.class)
class ServiceImportationParticipantsTest {

    @Mock
    private LecteurFichierParticipants lecteurFichierParticipants;
    @Mock
    private FormationDepot formationDepot;
    @Mock
    private UtilisateurDepot utilisateurDepot;
    @Mock
    private ParcoursDepot parcoursDepot;
    @Mock
    private EcritureLotsParticipants ecritureLotsParticipants;
    @Mock
    private ServiceJeton serviceJeton;
    @Mock
    private ServiceEmail serviceEmail;

    private ServiceImportationParticipants service;
    private final MultipartFile fichier = new MockMultipartFile("fichier", "participants.csv", "text/csv", "x".getBytes());

    @BeforeEach
    void creerService() {
        service = new ServiceImportationParticipants(lecteurFichierParticipants, formationDepot,
                utilisateurDepot, parcoursDepot, ecritureLotsParticipants, serviceJeton, serviceEmail,
                new LiensFrontend("http://localhost:4200"), org.mockito.Mockito.mock(ServiceJournalAdmin.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void creeLesNouveauxComptesAjouteLesParcoursEtRefuseLesConflits() {
        Formation web = avecId(new Formation("Développement web"), 10L);
        Formation data = avecId(new Formation("Data analyst"), 11L);
        Utilisateur awa = avecId(new Utilisateur("Kaboré", "Awa", "awa@exemple.com", Role.PARTICIPANT,
                StatutCompte.ACTIF), 1L);
        Utilisateur admin = avecId(new Utilisateur("Traoré", "ODC", "admin@odc.bf", Role.ADMIN,
                StatutCompte.ACTIF), 2L);
        Utilisateur nouveau = avecId(new Utilisateur("Sawadogo", "Fatou", "nouveau@exemple.com",
                Role.PARTICIPANT, StatutCompte.INVITATION_ENVOYEE), 3L);

        when(lecteurFichierParticipants.lire(fichier)).thenReturn(new ResultatLectureParticipants(
                List.of(
                        ligne(2, "nouveau@exemple.com", "Développement web", StatutParcours.TERMINEE),
                        ligne(3, "awa@exemple.com", "Data analyst", StatutParcours.EN_COURS),
                        ligne(4, "awa@exemple.com", "Développement web", StatutParcours.ABANDONNEE),
                        ligne(5, "admin@odc.bf", "Data analyst", StatutParcours.EN_COURS),
                        ligne(6, "supprime@exemple.com", "Formation supprimée", StatutParcours.EN_COURS)),
                List.of(new LigneParticipantRefusee(7, "Adresse e-mail invalide."))));
        when(formationDepot.findAllByOrderByIntituleAsc()).thenReturn(List.of(data, web));
        when(utilisateurDepot.findAllByEmails(anyList()))
                .thenReturn(List.of(awa, admin), List.of(nouveau));
        when(parcoursDepot.findAllByParticipantIds(List.of(1L)))
                .thenReturn(List.of(new Parcours(awa, web)));
        when(serviceJeton.creerJeton(nouveau, TypeJeton.ACTIVATION)).thenReturn("jeton-activation");

        ResultatImportationParticipants resultat = service.importer(fichier);

        assertThat(resultat.comptesCrees()).isEqualTo(1);
        assertThat(resultat.parcoursAjoutes()).isEqualTo(1);
        assertThat(resultat.lignesRefusees()).containsExactly(
                new LigneParticipantRefusee(4, "Ce participant est déjà inscrit dans cette formation."),
                new LigneParticipantRefusee(5, "Cette adresse e-mail appartient déjà à un compte administrateur."),
                new LigneParticipantRefusee(6, "Formation inconnue : Formation supprimée."),
                new LigneParticipantRefusee(7, "Adresse e-mail invalide."));

        ArgumentCaptor<List<NouveauCompte>> comptes = ArgumentCaptor.forClass(List.class);
        verify(ecritureLotsParticipants).insererUtilisateurs(comptes.capture());
        assertThat(comptes.getValue()).containsExactly(
                new NouveauCompte("Kaboré", "Awa", "nouveau@exemple.com"));

        ArgumentCaptor<List<NouveauParcours>> parcours = ArgumentCaptor.forClass(List.class);
        verify(ecritureLotsParticipants).insererParcoursEtPeriodes(parcours.capture());
        assertThat(parcours.getValue()).containsExactlyInAnyOrder(
                new NouveauParcours(1L, 11L, StatutParcours.EN_COURS),
                new NouveauParcours(3L, 10L, StatutParcours.TERMINEE));

        ArgumentCaptor<Utilisateur> destinataire = ArgumentCaptor.forClass(Utilisateur.class);
        ArgumentCaptor<String> lien = ArgumentCaptor.forClass(String.class);
        verify(serviceEmail).envoyerInvitation(destinataire.capture(), lien.capture());
        assertThat(destinataire.getValue()).isSameAs(nouveau);
        assertThat(lien.getValue()).isEqualTo("http://localhost:4200/activation?token=jeton-activation");
        verify(formationDepot, times(1)).findAllByOrderByIntituleAsc();
        verify(parcoursDepot, times(1)).findAllByParticipantIds(List.of(1L));
    }

    @Test
    @SuppressWarnings("unchecked")
    void traiteLesLignesParLotsDeDeuxCents() {
        Formation web = avecId(new Formation("Développement web"), 10L);
        List<LigneParticipantValide> lignes = new ArrayList<>();
        for (int i = 1; i <= 250; i++) {
            lignes.add(ligne(i + 1, "participant" + i + "@exemple.com", "Développement web",
                    StatutParcours.EN_COURS));
        }
        when(lecteurFichierParticipants.lire(fichier))
                .thenReturn(new ResultatLectureParticipants(lignes, List.of()));
        when(formationDepot.findAllByOrderByIntituleAsc()).thenReturn(List.of(web));
        Deque<List<Utilisateur>> reponsesEmails = new ArrayDeque<>(List.of(
                List.of(),
                utilisateurs(1, 200),
                List.of(),
                utilisateurs(201, 250)));
        when(utilisateurDepot.findAllByEmails(anyList())).thenAnswer(appel -> reponsesEmails.poll());
        when(serviceJeton.creerJeton(any(Utilisateur.class), eq(TypeJeton.ACTIVATION))).thenReturn("jeton");

        ResultatImportationParticipants resultat = service.importer(fichier);

        assertThat(resultat.comptesCrees()).isEqualTo(250);
        assertThat(resultat.parcoursAjoutes()).isZero();
        assertThat(resultat.lignesRefusees()).isEmpty();

        ArgumentCaptor<List<String>> emails = ArgumentCaptor.forClass(List.class);
        verify(utilisateurDepot, times(4)).findAllByEmails(emails.capture());
        assertThat(emails.getAllValues()).extracting(List::size).containsExactly(200, 200, 50, 50);

        ArgumentCaptor<List<NouveauCompte>> comptes = ArgumentCaptor.forClass(List.class);
        verify(ecritureLotsParticipants, times(2)).insererUtilisateurs(comptes.capture());
        assertThat(comptes.getAllValues()).extracting(List::size).containsExactly(200, 50);

        ArgumentCaptor<List<NouveauParcours>> parcours = ArgumentCaptor.forClass(List.class);
        verify(ecritureLotsParticipants, times(2)).insererParcoursEtPeriodes(parcours.capture());
        assertThat(parcours.getAllValues()).extracting(List::size).containsExactly(200, 50);
        assertThat(parcours.getAllValues().get(0).get(0))
                .isEqualTo(new NouveauParcours(1L, 10L, StatutParcours.EN_COURS));

        verify(parcoursDepot, never()).findAllByParticipantIds(anyList());
        verify(serviceJeton, times(250)).creerJeton(any(Utilisateur.class), eq(TypeJeton.ACTIVATION));
        verify(serviceEmail, times(250)).envoyerInvitation(any(Utilisateur.class), any(String.class));
        verify(formationDepot, times(1)).findAllByOrderByIntituleAsc();
    }

    @Test
    void neTouchePasALaBaseSiAucuneLigneNEstValide() {
        when(lecteurFichierParticipants.lire(fichier)).thenReturn(new ResultatLectureParticipants(
                List.of(), List.of(new LigneParticipantRefusee(2, "Adresse e-mail invalide."))));

        ResultatImportationParticipants resultat = service.importer(fichier);

        assertThat(resultat.comptesCrees()).isZero();
        assertThat(resultat.parcoursAjoutes()).isZero();
        assertThat(resultat.lignesRefusees()).containsExactly(
                new LigneParticipantRefusee(2, "Adresse e-mail invalide."));
        verifyNoInteractions(formationDepot, utilisateurDepot, parcoursDepot, ecritureLotsParticipants,
                serviceJeton, serviceEmail);
    }

    @Test
    void propageLesErreursDeLectureDuFichier() {
        when(lecteurFichierParticipants.lire(fichier))
                .thenThrow(new RequeteInvalideException("Le fichier est vide."));

        assertThatThrownBy(() -> service.importer(fichier))
                .isInstanceOf(RequeteInvalideException.class)
                .hasMessage("Le fichier est vide.");
        verifyNoInteractions(formationDepot, utilisateurDepot, parcoursDepot, ecritureLotsParticipants,
                serviceJeton, serviceEmail);
    }

    private List<Utilisateur> utilisateurs(int premier, int dernier) {
        List<Utilisateur> comptes = new ArrayList<>();
        for (int i = premier; i <= dernier; i++) {
            comptes.add(avecId(new Utilisateur("Nom" + i, "Prenom" + i,
                    "participant" + i + "@exemple.com", Role.PARTICIPANT,
                    StatutCompte.INVITATION_ENVOYEE), (long) i));
        }
        return comptes;
    }

    private LigneParticipantValide ligne(int numero, String email, String formation, StatutParcours statut) {
        return new LigneParticipantValide(numero, "Kaboré", "Awa", email, formation, statut);
    }

    private static <T> T avecId(T entite, Long id) {
        ReflectionTestUtils.setField(entite, "id", id);
        return entite;
    }
}
