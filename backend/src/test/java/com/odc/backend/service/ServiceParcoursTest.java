package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.multipart.MultipartFile;

import com.odc.backend.depot.AttestationDepot;
import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.ParcoursDepot;
import com.odc.backend.depot.PeriodeParcoursDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.ParcoursReponse;
import com.odc.backend.dto.PeriodeParcoursReponse;
import com.odc.backend.entite.Attestation;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Parcours;
import com.odc.backend.entite.PeriodeParcours;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.StatutParcours;
import com.odc.backend.entite.StatutVerification;
import com.odc.backend.entite.TypeFichier;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;
import com.odc.backend.service.StockageAttestations.FichierStocke;

/** Regles des formations suivies du participant (US 10, tache 4), sans base de donnees. */
@ExtendWith(MockitoExtension.class)
class ServiceParcoursTest {

    @Mock
    private UtilisateurDepot utilisateurDepot;
    @Mock
    private FormationDepot formationDepot;
    @Mock
    private ParcoursDepot parcoursDepot;
    @Mock
    private PeriodeParcoursDepot periodeParcoursDepot;
    @Mock
    private AttestationDepot attestationDepot;
    @Mock
    private StockageAttestations stockageAttestations;

    private ServiceParcours service;
    private final MultipartFile fichier = new MockMultipartFile("fichier", "attestation.pdf",
            "application/pdf", "%PDF-1.7".getBytes(StandardCharsets.ISO_8859_1));
    private final Principal principalAwa = () -> "awa@exemple.com";

    @BeforeEach
    void creerService() {
        service = new ServiceParcours(utilisateurDepot, formationDepot, parcoursDepot,
                periodeParcoursDepot, attestationDepot, stockageAttestations);
    }

    // ---------- Lister ----------

    @Test
    void listerRenvoyeLesParcoursAvecLeursFormationsEtPeriodesEnUneRequete() {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        Formation data = formation(11L, "Data analyst");
        Formation web = formation(10L, "Développement web");
        Parcours parcoursData = avecId(new Parcours(awa, data), 20L);
        Parcours parcoursWeb = avecId(new Parcours(awa, web), 21L);
        PeriodeParcours periodeData = periode(parcoursData, 30L, LocalDate.of(2024, 1, 8),
                LocalDate.of(2024, 6, 28), StatutParcours.TERMINEE, StatutVerification.VALIDE);
        PeriodeParcours periodeWeb = periode(parcoursWeb, 31L, LocalDate.of(2025, 1, 6),
                null, StatutParcours.EN_COURS, StatutVerification.EN_ATTENTE);
        Pageable pageable = PageRequest.of(0, 20);
        when(utilisateurDepot.findByEmailIgnoreCase("awa@exemple.com")).thenReturn(Optional.of(awa));
        when(parcoursDepot.trouverParParticipant(1L, pageable))
                .thenReturn(new PageImpl<>(List.of(parcoursData, parcoursWeb), pageable, 2));
        when(periodeParcoursDepot.findAllByParcoursIds(List.of(20L, 21L)))
                .thenReturn(List.of(periodeWeb, periodeData));

        Page<ParcoursReponse> page = service.lister(principalAwa, pageable);

        assertThat(page.getTotalElements()).isEqualTo(2);
        ParcoursReponse premier = page.getContent().get(0);
        assertThat(premier.id()).isEqualTo(20L);
        assertThat(premier.formation().id()).isEqualTo(11L);
        assertThat(premier.formation().intitule()).isEqualTo("Data analyst");
        assertThat(premier.periodes()).hasSize(1);
        PeriodeParcoursReponse periodeReponse = premier.periodes().get(0);
        assertThat(periodeReponse.id()).isEqualTo(30L);
        assertThat(periodeReponse.dateDebut()).isEqualTo(LocalDate.of(2024, 1, 8));
        assertThat(periodeReponse.dateFin()).isEqualTo(LocalDate.of(2024, 6, 28));
        assertThat(periodeReponse.statut()).isEqualTo(StatutParcours.TERMINEE);
        assertThat(periodeReponse.verification()).isEqualTo(StatutVerification.VALIDE);

        ParcoursReponse second = page.getContent().get(1);
        assertThat(second.periodes().get(0).verification()).isEqualTo(StatutVerification.EN_ATTENTE);
        assertThat(second.periodes().get(0).dateFin()).isNull();
        assertThat(second.periodes().get(0).motifRefus()).isNull();
        verify(periodeParcoursDepot, times(1)).findAllByParcoursIds(List.of(20L, 21L));
    }

    @Test
    void listerPlafonneLaTailleDePageA100() {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        when(utilisateurDepot.findByEmailIgnoreCase("awa@exemple.com")).thenReturn(Optional.of(awa));
        when(parcoursDepot.trouverParParticipant(eq(1L), any(Pageable.class)))
                .thenAnswer(appel -> Page.<Parcours>empty((Pageable) appel.getArgument(1)));

        service.lister(principalAwa, PageRequest.of(0, 500));

        verify(parcoursDepot).trouverParParticipant(eq(1L),
                argThat(pageable -> pageable.getPageSize() == 100));
    }

    @Test
    void listerSansParticipantConnecteRenvoie404() {
        assertThatThrownBy(() -> service.lister(null, PageRequest.of(0, 20)))
                .isInstanceOf(RessourceIntrouvableException.class)
                .hasMessage("Participant connecté introuvable.");
        verifyNoInteractions(utilisateurDepot, parcoursDepot, periodeParcoursDepot);

        when(utilisateurDepot.findByEmailIgnoreCase("inconnu@exemple.com")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.lister(() -> "inconnu@exemple.com", PageRequest.of(0, 20)))
                .isInstanceOf(RessourceIntrouvableException.class)
                .hasMessage("Participant connecté introuvable.");
    }

    @Test
    void listerRefuseUnCompteAdministrateur() {
        Utilisateur admin = new Utilisateur("Traoré", "ODC", "admin@odc.bf", Role.ADMIN, StatutCompte.ACTIF);
        quandParticipant("admin@odc.bf", admin);

        assertThatThrownBy(() -> service.lister(() -> "admin@odc.bf", PageRequest.of(0, 20)))
                .isInstanceOf(RessourceIntrouvableException.class)
                .hasMessage("Participant connecté introuvable.");
        verifyNoInteractions(parcoursDepot, periodeParcoursDepot);
    }

    // ---------- Declarer ----------

    @Test
    void declarerNouvelleFormationCreeParcoursPeriodeEnAttenteEtAttestation() {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        Formation web = formation(10L, "Développement web");
        quandParticipant("awa@exemple.com", awa);
        when(formationDepot.findById(10L)).thenReturn(Optional.of(web));
        when(parcoursDepot.findByParticipantIdAndFormationId(1L, 10L)).thenReturn(Optional.empty());
        when(stockageAttestations.stocker(fichier))
                .thenReturn(new FichierStocke("attestation.pdf", TypeFichier.PDF, 123L, "uuid.pdf"));
        when(parcoursDepot.saveAndFlush(any(Parcours.class))).thenAnswer(appel -> appel.getArgument(0));

        PeriodeParcoursReponse reponse = service.declarer(principalAwa, 10L,
                LocalDate.of(2025, 1, 6), LocalDate.of(2025, 6, 30),
                StatutParcours.TERMINEE, true, fichier);

        assertThat(reponse.statut()).isEqualTo(StatutParcours.TERMINEE);
        assertThat(reponse.dateDebut()).isEqualTo(LocalDate.of(2025, 1, 6));
        assertThat(reponse.dateFin()).isEqualTo(LocalDate.of(2025, 6, 30));
        assertThat(reponse.certificatObtenu()).isTrue();
        assertThat(reponse.verification()).isEqualTo(StatutVerification.EN_ATTENTE);
        assertThat(reponse.motifRefus()).isNull();

        ArgumentCaptor<Parcours> parcoursCapture = ArgumentCaptor.forClass(Parcours.class);
        verify(parcoursDepot).saveAndFlush(parcoursCapture.capture());
        Parcours cree = parcoursCapture.getValue();
        assertThat(cree.getParticipant().getId()).isEqualTo(1L);
        assertThat(cree.getFormation().getId()).isEqualTo(10L);
        assertThat(cree.getPeriodes()).hasSize(1);
        PeriodeParcours periodeCreee = cree.getPeriodes().get(0);
        assertThat(periodeCreee.getStatut()).isEqualTo(StatutParcours.TERMINEE);
        assertThat(periodeCreee.getDateDebut()).isEqualTo(LocalDate.of(2025, 1, 6));
        assertThat(periodeCreee.getDateFin()).isEqualTo(LocalDate.of(2025, 6, 30));
        assertThat(periodeCreee.isCertificatObtenu()).isTrue();
        assertThat(periodeCreee.getVerification()).isEqualTo(StatutVerification.EN_ATTENTE);
        assertThat(periodeCreee.getMotifRefus()).isNull();

        ArgumentCaptor<Attestation> attestationCapture = ArgumentCaptor.forClass(Attestation.class);
        verify(attestationDepot).saveAndFlush(attestationCapture.capture());
        Attestation attestation = attestationCapture.getValue();
        assertThat(attestation.getPeriode()).isSameAs(periodeCreee);
        assertThat(attestation.getNomOrigine()).isEqualTo("attestation.pdf");
        assertThat(attestation.getTypeFichier()).isEqualTo(TypeFichier.PDF);
        assertThat(attestation.getTaille()).isEqualTo(123L);
        assertThat(attestation.getEmplacement()).isEqualTo("uuid.pdf");
    }

    @Test
    void declarerFormationDejaSuivieAjouteUneNouvellePeriodeAuParcoursExistant() {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        Formation web = formation(10L, "Développement web");
        Parcours existant = avecId(new Parcours(awa, web), 9L);
        periode(existant, 20L, null, null, StatutParcours.EN_COURS, StatutVerification.VALIDE);
        quandParticipant("awa@exemple.com", awa);
        when(formationDepot.findById(10L)).thenReturn(Optional.of(web));
        when(parcoursDepot.findByParticipantIdAndFormationId(1L, 10L)).thenReturn(Optional.of(existant));
        when(stockageAttestations.stocker(fichier))
                .thenReturn(new FichierStocke("attestation.pdf", TypeFichier.PDF, 50L, "nouveau.pdf"));

        PeriodeParcoursReponse reponse = service.declarer(principalAwa, 10L,
                LocalDate.of(2024, 1, 8), LocalDate.of(2024, 6, 28),
                StatutParcours.TERMINEE, true, fichier);

        assertThat(reponse.verification()).isEqualTo(StatutVerification.EN_ATTENTE);
        assertThat(existant.getPeriodes()).hasSize(2);
        PeriodeParcours nouvelle = existant.getPeriodes().get(1);
        assertThat(nouvelle.getDateDebut()).isEqualTo(LocalDate.of(2024, 1, 8));
        assertThat(nouvelle.getStatut()).isEqualTo(StatutParcours.TERMINEE);
        verify(periodeParcoursDepot).saveAndFlush(nouvelle);
        verify(parcoursDepot).saveAndFlush(existant);
        ArgumentCaptor<Attestation> attestationCapture = ArgumentCaptor.forClass(Attestation.class);
        verify(attestationDepot).saveAndFlush(attestationCapture.capture());
        assertThat(attestationCapture.getValue().getPeriode()).isSameAs(nouvelle);
    }

    @Test
    void declarerAvecDatesQuiChevauchentUnePeriodeExistanteRenvoie409AvantDEcrireLeFichier() {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        Formation web = formation(10L, "Développement web");
        Parcours existant = avecId(new Parcours(awa, web), 9L);
        periode(existant, 20L, LocalDate.of(2024, 1, 1), LocalDate.of(2024, 6, 30),
                StatutParcours.TERMINEE, StatutVerification.VALIDE);
        quandParticipant("awa@exemple.com", awa);
        when(formationDepot.findById(10L)).thenReturn(Optional.of(web));
        when(parcoursDepot.findByParticipantIdAndFormationId(1L, 10L)).thenReturn(Optional.of(existant));

        assertThatThrownBy(() -> service.declarer(principalAwa, 10L,
                LocalDate.of(2024, 6, 15), LocalDate.of(2024, 12, 31),
                StatutParcours.EN_COURS, false, fichier))
                .isInstanceOf(ConflitException.class)
                .hasMessage("Ces dates chevauchent une période existante pour cette formation.");

        assertThat(existant.getPeriodes()).hasSize(1);
        verifyNoInteractions(stockageAttestations, attestationDepot);
        verify(parcoursDepot, never()).saveAndFlush(any(Parcours.class));
    }

    @Test
    void declarerAvecChevauchementSurUnePeriodeOuverteRenvoie409() {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        Formation web = formation(10L, "Développement web");
        Parcours existant = avecId(new Parcours(awa, web), 9L);
        periode(existant, 20L, LocalDate.of(2024, 1, 1), null,
                StatutParcours.EN_COURS, StatutVerification.EN_ATTENTE);
        quandParticipant("awa@exemple.com", awa);
        when(formationDepot.findById(10L)).thenReturn(Optional.of(web));
        when(parcoursDepot.findByParticipantIdAndFormationId(1L, 10L)).thenReturn(Optional.of(existant));

        assertThatThrownBy(() -> service.declarer(principalAwa, 10L,
                LocalDate.of(2025, 1, 1), LocalDate.of(2025, 6, 30),
                StatutParcours.TERMINEE, false, fichier))
                .isInstanceOf(ConflitException.class)
                .hasMessage("Ces dates chevauchent une période existante pour cette formation.");
        verifyNoInteractions(stockageAttestations, attestationDepot);
    }

    @Test
    void declarerAvecDatesIncoherentesRenvoie400SansToucherALaBase() {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        quandParticipant("awa@exemple.com", awa);

        assertThatThrownBy(() -> service.declarer(principalAwa, 10L,
                LocalDate.of(2025, 6, 30), LocalDate.of(2025, 1, 6),
                StatutParcours.TERMINEE, false, fichier))
                .isInstanceOf(RequeteInvalideException.class)
                .hasMessage("La date de fin ne peut pas précéder la date de début.");

        assertThatThrownBy(() -> service.declarer(principalAwa, 10L,
                null, LocalDate.of(2025, 6, 30), StatutParcours.TERMINEE, false, fichier))
                .isInstanceOf(RequeteInvalideException.class)
                .hasMessage("La date de début est obligatoire quand la date de fin est renseignée.");

        assertThatThrownBy(() -> service.declarer(principalAwa, 10L,
                null, null, null, false, fichier))
                .isInstanceOf(RequeteInvalideException.class)
                .hasMessage("Le statut de la formation est obligatoire.");

        verifyNoInteractions(formationDepot, parcoursDepot, attestationDepot, stockageAttestations);
    }

    @Test
    void declarerDansUneFormationInconnueRenvoie404() {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        quandParticipant("awa@exemple.com", awa);
        when(formationDepot.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.declarer(principalAwa, 999L, null, null,
                StatutParcours.EN_COURS, false, fichier))
                .isInstanceOf(RessourceIntrouvableException.class)
                .hasMessage("Formation introuvable.");
        verifyNoInteractions(parcoursDepot, attestationDepot, stockageAttestations);
    }

    @Test
    void declarerSupprimeLeFichierEcritSiLEnregistrementEnBaseEchoue() {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        Formation web = formation(10L, "Développement web");
        quandParticipant("awa@exemple.com", awa);
        when(formationDepot.findById(10L)).thenReturn(Optional.of(web));
        when(parcoursDepot.findByParticipantIdAndFormationId(1L, 10L)).thenReturn(Optional.empty());
        when(stockageAttestations.stocker(fichier))
                .thenReturn(new FichierStocke("attestation.pdf", TypeFichier.PDF, 123L, "uuid.pdf"));
        when(parcoursDepot.saveAndFlush(any(Parcours.class)))
                .thenThrow(new IllegalStateException("base indisponible"));

        assertThatThrownBy(() -> service.declarer(principalAwa, 10L, null, null,
                StatutParcours.EN_COURS, false, fichier))
                .isInstanceOf(IllegalStateException.class);

        verify(stockageAttestations).supprimerImmediatement("uuid.pdf");
        verifyNoInteractions(attestationDepot);
    }

    @Test
    void declarerAvecUnFichierRefuseNeCreeRien() {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        Formation web = formation(10L, "Développement web");
        quandParticipant("awa@exemple.com", awa);
        when(formationDepot.findById(10L)).thenReturn(Optional.of(web));
        when(parcoursDepot.findByParticipantIdAndFormationId(1L, 10L)).thenReturn(Optional.empty());
        when(stockageAttestations.stocker(fichier))
                .thenThrow(new RequeteInvalideException("Le fichier doit être une attestation PDF, JPG ou PNG."));

        assertThatThrownBy(() -> service.declarer(principalAwa, 10L, null, null,
                StatutParcours.EN_COURS, false, fichier))
                .isInstanceOf(RequeteInvalideException.class)
                .hasMessage("Le fichier doit être une attestation PDF, JPG ou PNG.");
        verify(parcoursDepot, never()).saveAndFlush(any(Parcours.class));
        verifyNoInteractions(attestationDepot);
    }

    // ---------- Modifier ----------

    @Test
    void modifierUnePeriodeRefuseeLaRemetEnAttenteEtRemplaceLAttestation() {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        Formation web = formation(10L, "Développement web");
        Parcours parcours = avecId(new Parcours(awa, web), 9L);
        PeriodeParcours periode = periode(parcours, 5L, LocalDate.of(2024, 1, 1),
                LocalDate.of(2024, 6, 30), StatutParcours.EN_COURS, StatutVerification.REFUSE);
        Attestation ancienne = new Attestation(periode, "ancien.pdf", TypeFichier.PDF, 100L, "ancien-uuid.pdf");
        quandParticipant("awa@exemple.com", awa);
        when(periodeParcoursDepot.findByIdAvecParcours(5L)).thenReturn(Optional.of(periode));
        when(attestationDepot.findByPeriodeId(5L)).thenReturn(Optional.of(ancienne));
        when(stockageAttestations.stocker(fichier))
                .thenReturn(new FichierStocke("nouveau.png", TypeFichier.PNG, 200L, "nouveau-uuid.png"));

        PeriodeParcoursReponse reponse = service.modifier(principalAwa, 5L,
                LocalDate.of(2024, 2, 1), LocalDate.of(2024, 7, 31),
                StatutParcours.TERMINEE, true, fichier);

        assertThat(periode.getVerification()).isEqualTo(StatutVerification.EN_ATTENTE);
        assertThat(periode.getMotifRefus()).isNull();
        assertThat(periode.getDateDebut()).isEqualTo(LocalDate.of(2024, 2, 1));
        assertThat(periode.getDateFin()).isEqualTo(LocalDate.of(2024, 7, 31));
        assertThat(periode.getStatut()).isEqualTo(StatutParcours.TERMINEE);
        assertThat(periode.isCertificatObtenu()).isTrue();
        assertThat(reponse.verification()).isEqualTo(StatutVerification.EN_ATTENTE);
        assertThat(reponse.motifRefus()).isNull();

        verify(attestationDepot).delete(ancienne);
        verify(attestationDepot).flush();
        ArgumentCaptor<Attestation> capture = ArgumentCaptor.forClass(Attestation.class);
        verify(attestationDepot).saveAndFlush(capture.capture());
        Attestation nouvelle = capture.getValue();
        assertThat(nouvelle.getPeriode()).isSameAs(periode);
        assertThat(nouvelle.getNomOrigine()).isEqualTo("nouveau.png");
        assertThat(nouvelle.getTypeFichier()).isEqualTo(TypeFichier.PNG);
        assertThat(nouvelle.getTaille()).isEqualTo(200L);
        assertThat(nouvelle.getEmplacement()).isEqualTo("nouveau-uuid.png");
        verify(stockageAttestations).supprimerApresCommit("ancien-uuid.pdf");
        verify(stockageAttestations, never()).supprimerImmediatement(anyString());
        verify(parcoursDepot).saveAndFlush(parcours);
    }

    @Test
    void modifierSansNouveauFichierGardeLAttestationExistante() {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        Formation web = formation(10L, "Développement web");
        Parcours parcours = avecId(new Parcours(awa, web), 9L);
        PeriodeParcours periode = periode(parcours, 5L, LocalDate.of(2024, 1, 1),
                LocalDate.of(2024, 6, 30), StatutParcours.EN_COURS, StatutVerification.EN_ATTENTE);
        quandParticipant("awa@exemple.com", awa);
        when(periodeParcoursDepot.findByIdAvecParcours(5L)).thenReturn(Optional.of(periode));

        PeriodeParcoursReponse reponse = service.modifier(principalAwa, 5L,
                LocalDate.of(2024, 1, 8), LocalDate.of(2024, 6, 28),
                StatutParcours.TERMINEE, false, null);

        assertThat(reponse.statut()).isEqualTo(StatutParcours.TERMINEE);
        assertThat(reponse.dateDebut()).isEqualTo(LocalDate.of(2024, 1, 8));
        assertThat(reponse.verification()).isEqualTo(StatutVerification.EN_ATTENTE);
        verify(parcoursDepot).saveAndFlush(parcours);
        verifyNoInteractions(attestationDepot, stockageAttestations);
    }

    @Test
    void modifierUnePeriodeValideRenvoie409SansRienModifier() {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        Formation web = formation(10L, "Développement web");
        Parcours parcours = avecId(new Parcours(awa, web), 9L);
        PeriodeParcours periode = periode(parcours, 5L, LocalDate.of(2024, 1, 1),
                LocalDate.of(2024, 6, 30), StatutParcours.TERMINEE, StatutVerification.VALIDE);
        quandParticipant("awa@exemple.com", awa);
        when(periodeParcoursDepot.findByIdAvecParcours(5L)).thenReturn(Optional.of(periode));

        assertThatThrownBy(() -> service.modifier(principalAwa, 5L,
                LocalDate.of(2024, 2, 1), null, StatutParcours.ABANDONNEE, false, fichier))
                .isInstanceOf(ConflitException.class)
                .hasMessage("Une période validée ne peut pas être modifiée.");
        assertThat(periode.getDateDebut()).isEqualTo(LocalDate.of(2024, 1, 1));
        verify(parcoursDepot, never()).saveAndFlush(any(Parcours.class));
        verifyNoInteractions(attestationDepot, stockageAttestations);
    }

    @Test
    void modifierLaPeriodeDUnAutreParticipantRenvoie404() {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        Utilisateur autre = participant(2L, "autre@exemple.com");
        Formation web = formation(10L, "Développement web");
        Parcours parcoursAutre = avecId(new Parcours(autre, web), 9L);
        PeriodeParcours periode = periode(parcoursAutre, 5L, null, null,
                StatutParcours.EN_COURS, StatutVerification.EN_ATTENTE);
        quandParticipant("awa@exemple.com", awa);
        when(periodeParcoursDepot.findByIdAvecParcours(5L)).thenReturn(Optional.of(periode));

        assertThatThrownBy(() -> service.modifier(principalAwa, 5L, null, null,
                StatutParcours.EN_COURS, false, fichier))
                .isInstanceOf(RessourceIntrouvableException.class)
                .hasMessage("Période introuvable.");
        assertThat(periode.getStatut()).isEqualTo(StatutParcours.EN_COURS);
        verify(parcoursDepot, never()).saveAndFlush(any(Parcours.class));
        verifyNoInteractions(attestationDepot, stockageAttestations);
    }

    @Test
    void modifierAvecChevauchementDUneAutrePeriodeRenvoie409() {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        Formation web = formation(10L, "Développement web");
        Parcours parcours = avecId(new Parcours(awa, web), 9L);
        periode(parcours, 5L, LocalDate.of(2024, 1, 1), LocalDate.of(2024, 6, 30),
                StatutParcours.TERMINEE, StatutVerification.EN_ATTENTE);
        periode(parcours, 6L, LocalDate.of(2024, 7, 1), LocalDate.of(2024, 12, 31),
                StatutParcours.TERMINEE, StatutVerification.VALIDE);
        quandParticipant("awa@exemple.com", awa);
        when(periodeParcoursDepot.findByIdAvecParcours(5L)).thenReturn(Optional.of(parcours.getPeriodes().get(0)));

        assertThatThrownBy(() -> service.modifier(principalAwa, 5L,
                LocalDate.of(2024, 6, 15), LocalDate.of(2024, 12, 15),
                StatutParcours.TERMINEE, false, fichier))
                .isInstanceOf(ConflitException.class)
                .hasMessage("Ces dates chevauchent une période existante pour cette formation.");
        verify(parcoursDepot, never()).saveAndFlush(any(Parcours.class));
        verifyNoInteractions(attestationDepot, stockageAttestations);
    }

    @Test
    void modifierNettoieLaNouvelleAttestationSiLaBaseEchoue() {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        Formation web = formation(10L, "Développement web");
        Parcours parcours = avecId(new Parcours(awa, web), 9L);
        PeriodeParcours periode = periode(parcours, 5L, null, null,
                StatutParcours.EN_COURS, StatutVerification.REFUSE);
        Attestation ancienne = new Attestation(periode, "ancien.pdf", TypeFichier.PDF, 100L, "ancien-uuid.pdf");
        quandParticipant("awa@exemple.com", awa);
        when(periodeParcoursDepot.findByIdAvecParcours(5L)).thenReturn(Optional.of(periode));
        when(attestationDepot.findByPeriodeId(5L)).thenReturn(Optional.of(ancienne));
        when(stockageAttestations.stocker(fichier))
                .thenReturn(new FichierStocke("nouveau.pdf", TypeFichier.PDF, 200L, "nouveau-uuid.pdf"));
        doThrow(new IllegalStateException("base indisponible"))
                .when(attestationDepot).saveAndFlush(any(Attestation.class));

        assertThatThrownBy(() -> service.modifier(principalAwa, 5L, null, null,
                StatutParcours.EN_COURS, false, fichier))
                .isInstanceOf(IllegalStateException.class);

        verify(stockageAttestations).supprimerImmediatement("nouveau-uuid.pdf");
        verify(stockageAttestations, never()).supprimerApresCommit(anyString());
    }

    // ---------- Supprimer ----------

    @Test
    void supprimerLaDernierePeriodeSupprimeAussiLeParcoursEtLEmplacementDeLAttestation() {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        Formation web = formation(10L, "Développement web");
        Parcours parcours = avecId(new Parcours(awa, web), 9L);
        PeriodeParcours periode = periode(parcours, 5L, null, null,
                StatutParcours.EN_COURS, StatutVerification.EN_ATTENTE);
        Attestation attestation = new Attestation(periode, "attestation.pdf", TypeFichier.PDF, 100L,
                "uuid.pdf");
        quandParticipant("awa@exemple.com", awa);
        when(periodeParcoursDepot.findByIdAvecParcours(5L)).thenReturn(Optional.of(periode));
        when(attestationDepot.findByPeriodeId(5L)).thenReturn(Optional.of(attestation));

        service.supprimer(principalAwa, 5L);

        assertThat(parcours.getPeriodes()).isEmpty();
        verify(attestationDepot).delete(attestation);
        verify(attestationDepot).flush();
        verify(stockageAttestations).supprimerApresCommit("uuid.pdf");
        verify(parcoursDepot).delete(parcours);
        verify(parcoursDepot).flush();
        verify(parcoursDepot, never()).save(any(Parcours.class));
    }

    @Test
    void supprimerUnePeriodeParmiDEuxConserveLeParcours() {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        Formation web = formation(10L, "Développement web");
        Parcours parcours = avecId(new Parcours(awa, web), 9L);
        PeriodeParcours periode = periode(parcours, 5L, null, null,
                StatutParcours.EN_COURS, StatutVerification.REFUSE);
        periode(parcours, 6L, null, null, StatutParcours.EN_COURS, StatutVerification.VALIDE);
        quandParticipant("awa@exemple.com", awa);
        when(periodeParcoursDepot.findByIdAvecParcours(5L)).thenReturn(Optional.of(periode));
        when(attestationDepot.findByPeriodeId(5L)).thenReturn(Optional.empty());

        service.supprimer(principalAwa, 5L);

        assertThat(parcours.getPeriodes()).hasSize(1);
        assertThat(parcours.getPeriodes().get(0).getId()).isEqualTo(6L);
        verify(parcoursDepot).save(parcours);
        verify(parcoursDepot).flush();
        verify(parcoursDepot, never()).delete(any(Parcours.class));
        verifyNoInteractions(stockageAttestations);
    }

    @Test
    void supprimerUnePeriodeValideRenvoie409() {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        Formation web = formation(10L, "Développement web");
        Parcours parcours = avecId(new Parcours(awa, web), 9L);
        PeriodeParcours periode = periode(parcours, 5L, null, null,
                StatutParcours.TERMINEE, StatutVerification.VALIDE);
        quandParticipant("awa@exemple.com", awa);
        when(periodeParcoursDepot.findByIdAvecParcours(5L)).thenReturn(Optional.of(periode));

        assertThatThrownBy(() -> service.supprimer(principalAwa, 5L))
                .isInstanceOf(ConflitException.class)
                .hasMessage("Une période validée ne peut pas être supprimée.");
        assertThat(parcours.getPeriodes()).hasSize(1);
        verify(parcoursDepot, never()).delete(any(Parcours.class));
        verifyNoInteractions(attestationDepot, stockageAttestations);
    }

    @Test
    void supprimerLaPeriodeDUnAutreParticipantRenvoie404() {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        Utilisateur autre = participant(2L, "autre@exemple.com");
        Formation web = formation(10L, "Développement web");
        Parcours parcoursAutre = avecId(new Parcours(autre, web), 9L);
        PeriodeParcours periode = periode(parcoursAutre, 5L, null, null,
                StatutParcours.EN_COURS, StatutVerification.EN_ATTENTE);
        quandParticipant("awa@exemple.com", awa);
        when(periodeParcoursDepot.findByIdAvecParcours(5L)).thenReturn(Optional.of(periode));

        assertThatThrownBy(() -> service.supprimer(principalAwa, 5L))
                .isInstanceOf(RessourceIntrouvableException.class)
                .hasMessage("Période introuvable.");
        verify(parcoursDepot, never()).delete(any(Parcours.class));
        verify(parcoursDepot, never()).save(any(Parcours.class));
        verifyNoInteractions(attestationDepot, stockageAttestations);
    }

    @Test
    void supprimerUnePeriodeInconnueRenvoie404() {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        quandParticipant("awa@exemple.com", awa);
        when(periodeParcoursDepot.findByIdAvecParcours(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.supprimer(principalAwa, 999L))
                .isInstanceOf(RessourceIntrouvableException.class)
                .hasMessage("Période introuvable.");
    }

    // ---------- Outils ----------

    private void quandParticipant(String email, Utilisateur utilisateur) {
        when(utilisateurDepot.findByEmailIgnoreCase(email)).thenReturn(Optional.of(utilisateur));
    }

    private Utilisateur participant(Long id, String email) {
        return avecId(new Utilisateur("Kaboré", "Awa", email, Role.PARTICIPANT, StatutCompte.ACTIF), id);
    }

    private Formation formation(Long id, String intitule) {
        return avecId(new Formation(intitule), id);
    }

    private PeriodeParcours periode(Parcours parcours, Long id, LocalDate dateDebut, LocalDate dateFin,
            StatutParcours statut, StatutVerification verification) {
        PeriodeParcours periode = avecId(parcours.ajouterPeriode(statut, dateDebut, dateFin, false), id);
        if (verification == StatutVerification.VALIDE) {
            periode.valider();
        } else if (verification == StatutVerification.REFUSE) {
            periode.refuser("Attestation illisible.");
        }
        return periode;
    }

    private static <T> T avecId(T entite, Long id) {
        ReflectionTestUtils.setField(entite, "id", id);
        return entite;
    }
}
