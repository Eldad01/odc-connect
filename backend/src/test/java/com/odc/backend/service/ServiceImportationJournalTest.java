package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.multipart.MultipartFile;

import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.ParcoursDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.LigneParticipantRefusee;
import com.odc.backend.dto.LigneParticipantValide;
import com.odc.backend.dto.ResultatLectureParticipants;
import com.odc.backend.entite.ActionAdmin;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.StatutParcours;
import com.odc.backend.entite.TypeCibleJournal;
import com.odc.backend.entite.Utilisateur;

/** Trace de l'importation dans le journal des administrateurs : réussie ou interrompue. */
class ServiceImportationJournalTest {

    private final LecteurFichierParticipants lecteur = mock(LecteurFichierParticipants.class);
    private final FormationDepot formationDepot = mock(FormationDepot.class);
    private final UtilisateurDepot utilisateurDepot = mock(UtilisateurDepot.class);
    private final EcritureLotsParticipants ecriture = mock(EcritureLotsParticipants.class);
    private final ServiceJeton serviceJeton = mock(ServiceJeton.class);
    private final ServiceJournalAdmin journal = mock(ServiceJournalAdmin.class);
    private final MultipartFile fichier = new MockMultipartFile("fichier", "participants.csv", "text/csv",
            "x".getBytes());
    private ServiceImportationParticipants service;

    @BeforeEach
    void creerService() {
        service = new ServiceImportationParticipants(lecteur, formationDepot, utilisateurDepot,
                mock(ParcoursDepot.class), ecriture, serviceJeton, mock(ServiceEmail.class),
                new LiensFrontend("http://localhost:4200"), journal);
        Formation web = new Formation("Développement web");
        ReflectionTestUtils.setField(web, "id", 10L);
        when(formationDepot.findAllByOrderByIntituleAsc()).thenReturn(List.of(web));
        when(serviceJeton.creerJeton(any(), any())).thenReturn("jeton");
    }

    @Test
    void uneImportationReussieLaisseUneSeuleTraceAvecLesNombres() {
        lire(3, 1);
        when(utilisateurDepot.findAllByEmails(anyList())).thenReturn(List.of(), comptes(1, 3));

        service.importer(fichier);

        verify(journal).tracer(ActionAdmin.PARTICIPANTS_IMPORTES, TypeCibleJournal.IMPORTATION, null,
                Map.of("inscrits", 3, "parcoursAjoutes", 0, "rejetes", 1));
        verify(journal, never()).tracerHorsAction(any(), any(), any(), any());
    }

    @Test
    void uneImportationInterrompueLaisseUneTraceAPartAvecLeNombreDeLignesTraitees() {
        lire(250, 2);
        when(utilisateurDepot.findAllByEmails(anyList()))
                .thenReturn(List.of(), comptes(1, 200), List.of(), comptes(201, 250));
        doNothing().doThrow(new IllegalStateException("Base indisponible"))
                .when(ecriture).insererParcoursEtPeriodes(anyList());

        assertThatThrownBy(() -> service.importer(fichier)).isInstanceOf(IllegalStateException.class);

        verify(journal).tracerHorsAction(eq(ActionAdmin.PARTICIPANTS_IMPORT_ANNULE),
                eq(TypeCibleJournal.IMPORTATION), isNull(), eq(Map.of("lignesTraitees", 200, "rejetes", 2)));
        verify(journal, never()).tracer(any(), any(), any(), any());
    }

    @Test
    void siLaTraceEchoueCEstLErreurDOrigineQuiEstRenvoyee() {
        lire(250, 0);
        when(utilisateurDepot.findAllByEmails(anyList()))
                .thenReturn(List.of(), comptes(1, 200), List.of(), comptes(201, 250));
        IllegalStateException origine = new IllegalStateException("Base indisponible");
        doNothing().doThrow(origine).when(ecriture).insererParcoursEtPeriodes(anyList());
        doThrow(new IllegalStateException("Journal indisponible"))
                .when(journal).tracerHorsAction(any(), any(), any(), any());

        assertThatThrownBy(() -> service.importer(fichier)).isSameAs(origine);
    }

    @Test
    void unFichierRefuseDAvanceNeLaisseAucuneTrace() {
        doThrow(new com.odc.backend.exception.RequeteInvalideException("Le fichier est vide."))
                .when(lecteur).lire(fichier);

        assertThatThrownBy(() -> service.importer(fichier));

        verify(journal, never()).tracer(any(), any(), any(), any());
        verify(journal, never()).tracerHorsAction(any(), any(), any(), any());
    }

    private void lire(int valides, int refusees) {
        List<LigneParticipantValide> lignes = new ArrayList<>();
        for (int i = 1; i <= valides; i++) {
            lignes.add(new LigneParticipantValide(i + 1, "Kaboré", "Awa", "participant" + i + "@exemple.com",
                    "Développement web", StatutParcours.EN_COURS));
        }
        List<LigneParticipantRefusee> refus = new ArrayList<>();
        for (int i = 0; i < refusees; i++) {
            refus.add(new LigneParticipantRefusee(1000 + i, "Adresse e-mail invalide."));
        }
        when(lecteur.lire(fichier)).thenReturn(new ResultatLectureParticipants(lignes, refus));
    }

    private static List<Utilisateur> comptes(int premier, int dernier) {
        List<Utilisateur> comptes = new ArrayList<>();
        for (int i = premier; i <= dernier; i++) {
            Utilisateur compte = new Utilisateur("Nom" + i, "Prenom" + i, "participant" + i + "@exemple.com",
                    Role.PARTICIPANT, StatutCompte.INVITATION_ENVOYEE);
            ReflectionTestUtils.setField(compte, "id", (long) i);
            comptes.add(compte);
        }
        return comptes;
    }
}
