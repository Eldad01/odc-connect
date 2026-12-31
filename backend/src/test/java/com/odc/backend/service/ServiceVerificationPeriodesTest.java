package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.security.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

import com.odc.backend.depot.PeriodeParcoursDepot;
import com.odc.backend.dto.PeriodeVerificationReponse;
import com.odc.backend.dto.VerificationPeriodeRequete;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Parcours;
import com.odc.backend.entite.PeriodeParcours;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.StatutParcours;
import com.odc.backend.entite.StatutVerification;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.AccesRefuseException;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;

/**
 * Regles de la verification des periodes declarees (US 10, tache 5), sans base
 * de donnees.
 */
@ExtendWith(MockitoExtension.class)
class ServiceVerificationPeriodesTest {

    @Mock
    private ServiceUtilisateurConnecte serviceUtilisateurConnecte;
    @Mock
    private PeriodeParcoursDepot periodeParcoursDepot;
    @Mock
    private ServiceEmail serviceEmail;

    private ServiceVerificationPeriodes service;
    private final Principal principalAdmin = () -> "admin@odc.bf";
    private final Principal principalAwa = () -> "awa@exemple.com";
    private Utilisateur admin;

    @BeforeEach
    void creerService() {
        service = new ServiceVerificationPeriodes(serviceUtilisateurConnecte, periodeParcoursDepot, serviceEmail, org.mockito.Mockito.mock(ServiceJournalAdmin.class));
        admin = avecId(new Utilisateur("Traoré", "ODC", "admin@odc.bf", Role.ADMIN, StatutCompte.ACTIF), 99L);
    }

    // ---------- Liste des periodes a verifier ----------

    @Test
    void listerIndiqueNouveauParcoursOuNouvellePeriodeAvecLesPeriodesValidees() {
        quandAdmin();
        Utilisateur awa = participant(1L, "awa@exemple.com");
        Utilisateur autre = participant(2L, "autre@exemple.com");
        Formation web = formation(10L, "Développement web");
        Formation data = formation(11L, "Data analyst");
        Parcours parcoursAwa = avecId(new Parcours(awa, web), 20L);
        Parcours parcoursAutre = avecId(new Parcours(autre, data), 21L);
        PeriodeParcours dejaValidee = periode(parcoursAwa, 30L, LocalDate.of(2024, 1, 8),
                LocalDate.of(2024, 6, 28), StatutParcours.TERMINEE, StatutVerification.VALIDE);
        PeriodeParcours nouvellePeriode = periode(parcoursAwa, 31L, LocalDate.of(2025, 1, 6),
                LocalDate.of(2025, 6, 30), StatutParcours.TERMINEE, StatutVerification.EN_ATTENTE);
        PeriodeParcours premierParcours = periode(parcoursAutre, 32L, null, null,
                StatutParcours.EN_COURS, StatutVerification.EN_ATTENTE);
        Pageable pageable = PageRequest.of(0, 20);
        when(periodeParcoursDepot.trouverPourVerification(StatutVerification.EN_ATTENTE, pageable))
                .thenReturn(new PageImpl<>(List.of(nouvellePeriode, premierParcours), pageable, 2));
        when(periodeParcoursDepot.findAllByParcoursIdsAndVerification(List.of(20L, 21L),
                StatutVerification.VALIDE)).thenReturn(List.of(dejaValidee));

        Page<PeriodeVerificationReponse> page = service.lister(principalAdmin, StatutVerification.EN_ATTENTE,
                pageable);

        assertThat(page.getTotalElements()).isEqualTo(2);
        PeriodeVerificationReponse itemNouvellePeriode = page.getContent().get(0);
        assertThat(itemNouvellePeriode.id()).isEqualTo(31L);
        assertThat(itemNouvellePeriode.parcoursId()).isEqualTo(20L);
        assertThat(itemNouvellePeriode.formation().intitule()).isEqualTo("Développement web");
        assertThat(itemNouvellePeriode.participant().email()).isEqualTo("awa@exemple.com");
        assertThat(itemNouvellePeriode.verification()).isEqualTo(StatutVerification.EN_ATTENTE);
        assertThat(itemNouvellePeriode.nouveauParcours()).isFalse();
        assertThat(itemNouvellePeriode.periodesValidees()).hasSize(1);
        assertThat(itemNouvellePeriode.periodesValidees().get(0).id()).isEqualTo(30L);
        assertThat(itemNouvellePeriode.periodesValidees().get(0).verification())
                .isEqualTo(StatutVerification.VALIDE);

        PeriodeVerificationReponse itemPremierParcours = page.getContent().get(1);
        assertThat(itemPremierParcours.id()).isEqualTo(32L);
        assertThat(itemPremierParcours.participant().email()).isEqualTo("autre@exemple.com");
        assertThat(itemPremierParcours.formation().intitule()).isEqualTo("Data analyst");
        assertThat(itemPremierParcours.nouveauParcours()).isTrue();
        assertThat(itemPremierParcours.periodesValidees()).isEmpty();
        verify(periodeParcoursDepot).findAllByParcoursIdsAndVerification(List.of(20L, 21L),
                StatutVerification.VALIDE);
    }

    @Test
    void listerSansFiltreChargeToutesLesPeriodesSansRequeteDHistoriqueSiPageVide() {
        quandAdmin();
        Pageable pageable = PageRequest.of(0, 20);
        when(periodeParcoursDepot.trouverToutesPourVerification(pageable))
                .thenReturn(Page.empty(pageable));

        Page<PeriodeVerificationReponse> page = service.lister(principalAdmin, null, pageable);

        assertThat(page).isEmpty();
        verify(periodeParcoursDepot, never()).trouverPourVerification(any(), any());
        verify(periodeParcoursDepot, never()).findAllByParcoursIdsAndVerification(anyCollection(), any());
    }

    @Test
    void listerPlafonneLaTailleDePageA100() {
        quandAdmin();
        Pageable demande = PageRequest.of(2, 500);
        Pageable attendu = PageRequest.of(2, 100);
        when(periodeParcoursDepot.trouverPourVerification(StatutVerification.REFUSE, attendu))
                .thenReturn(Page.empty(attendu));

        Page<PeriodeVerificationReponse> page = service.lister(principalAdmin, StatutVerification.REFUSE,
                demande);

        assertThat(page.getSize()).isEqualTo(100);
        verify(periodeParcoursDepot).trouverPourVerification(StatutVerification.REFUSE, attendu);
    }

    @Test
    void listerRefuseUnParticipantEn403() {
        when(serviceUtilisateurConnecte.administrateur(principalAwa))
                .thenThrow(new AccesRefuseException(
                        "Accès refusé : cette action est réservée à un administrateur."));

        assertThatThrownBy(() -> service.lister(principalAwa, StatutVerification.EN_ATTENTE,
                PageRequest.of(0, 20)))
                .isInstanceOf(AccesRefuseException.class)
                .hasMessage("Accès refusé : cette action est réservée à un administrateur.");
        verifyNoInteractions(periodeParcoursDepot, serviceEmail);
    }

    // ---------- Verification ----------

    @Test
    void validerUnePeriodeEnAttenteLaMarqueValideEnvoieLEmailEtRenvoyeLHistorique() {
        quandAdmin();
        Utilisateur awa = participant(1L, "awa@exemple.com");
        Parcours parcours = avecId(new Parcours(awa, formation(10L, "Développement web")), 20L);
        PeriodeParcours periode = periode(parcours, 30L, LocalDate.of(2025, 1, 6),
                LocalDate.of(2025, 6, 30), StatutParcours.TERMINEE, StatutVerification.EN_ATTENTE);
        when(periodeParcoursDepot.findByIdAvecParcours(30L)).thenReturn(Optional.of(periode));
        when(periodeParcoursDepot.saveAndFlush(periode)).thenReturn(periode);
        when(periodeParcoursDepot.findAllByParcoursIdsAndVerification(List.of(20L),
                StatutVerification.VALIDE)).thenAnswer(appel -> List.of(periode));
        doAnswer(appel -> {
            assertThat(periode.getVerification()).isEqualTo(StatutVerification.VALIDE);
            assertThat(periode.getMotifRefus()).isNull();
            return null;
        }).when(serviceEmail).reponseVerification(awa, periode);

        PeriodeVerificationReponse reponse = service.verifier(principalAdmin, 30L,
                new VerificationPeriodeRequete(StatutVerification.VALIDE, "motif ignoré"));

        assertThat(periode.getVerification()).isEqualTo(StatutVerification.VALIDE);
        assertThat(periode.getMotifRefus()).isNull();
        assertThat(reponse.id()).isEqualTo(30L);
        assertThat(reponse.verification()).isEqualTo(StatutVerification.VALIDE);
        assertThat(reponse.motifRefus()).isNull();
        assertThat(reponse.nouveauParcours()).isFalse();
        assertThat(reponse.periodesValidees()).hasSize(1);
        assertThat(reponse.periodesValidees().get(0).id()).isEqualTo(30L);
        InOrder ordre = inOrder(periodeParcoursDepot, serviceEmail);
        ordre.verify(periodeParcoursDepot).saveAndFlush(periode);
        ordre.verify(serviceEmail).reponseVerification(awa, periode);
    }

    @Test
    void refuserAvecMotifEnregistreLeMotifEtEnvoieLEmailApresLaDecision() {
        quandAdmin();
        Utilisateur awa = participant(1L, "awa@exemple.com");
        Parcours parcours = avecId(new Parcours(awa, formation(10L, "Développement web")), 20L);
        PeriodeParcours periode = periode(parcours, 30L, LocalDate.of(2025, 1, 6),
                LocalDate.of(2025, 6, 30), StatutParcours.TERMINEE, StatutVerification.EN_ATTENTE);
        when(periodeParcoursDepot.findByIdAvecParcours(30L)).thenReturn(Optional.of(periode));
        when(periodeParcoursDepot.saveAndFlush(periode)).thenReturn(periode);
        when(periodeParcoursDepot.findAllByParcoursIdsAndVerification(List.of(20L),
                StatutVerification.VALIDE)).thenReturn(List.of());
        doAnswer(appel -> {
            assertThat(periode.getVerification()).isEqualTo(StatutVerification.REFUSE);
            assertThat(periode.getMotifRefus()).isEqualTo("Attestation illisible.");
            return null;
        }).when(serviceEmail).reponseVerification(awa, periode);

        PeriodeVerificationReponse reponse = service.verifier(principalAdmin, 30L,
                new VerificationPeriodeRequete(StatutVerification.REFUSE, "  Attestation illisible.  "));

        assertThat(periode.getVerification()).isEqualTo(StatutVerification.REFUSE);
        assertThat(periode.getMotifRefus()).isEqualTo("Attestation illisible.");
        assertThat(reponse.verification()).isEqualTo(StatutVerification.REFUSE);
        assertThat(reponse.motifRefus()).isEqualTo("Attestation illisible.");
        assertThat(reponse.nouveauParcours()).isTrue();
        assertThat(reponse.periodesValidees()).isEmpty();
        verify(serviceEmail).reponseVerification(awa, periode);
    }

    @Test
    void refuserUneNouvellePeriodeDuneFormationDejaValideeConserveLHistorique() {
        quandAdmin();
        Utilisateur awa = participant(1L, "awa@exemple.com");
        Parcours parcours = avecId(new Parcours(awa, formation(10L, "Développement web")), 20L);
        PeriodeParcours validee = periode(parcours, 29L, LocalDate.of(2024, 1, 8),
                LocalDate.of(2024, 6, 28), StatutParcours.TERMINEE, StatutVerification.VALIDE);
        PeriodeParcours aRefuser = periode(parcours, 30L, LocalDate.of(2025, 1, 6),
                LocalDate.of(2025, 6, 30), StatutParcours.TERMINEE, StatutVerification.EN_ATTENTE);
        when(periodeParcoursDepot.findByIdAvecParcours(30L)).thenReturn(Optional.of(aRefuser));
        when(periodeParcoursDepot.saveAndFlush(aRefuser)).thenReturn(aRefuser);
        when(periodeParcoursDepot.findAllByParcoursIdsAndVerification(List.of(20L),
                StatutVerification.VALIDE)).thenReturn(List.of(validee));

        PeriodeVerificationReponse reponse = service.verifier(principalAdmin, 30L,
                new VerificationPeriodeRequete(StatutVerification.REFUSE, "Dates incorrectes."));

        assertThat(reponse.nouveauParcours()).isFalse();
        assertThat(reponse.periodesValidees()).hasSize(1);
        assertThat(reponse.periodesValidees().get(0).id()).isEqualTo(29L);
        verify(serviceEmail).reponseVerification(awa, aRefuser);
    }

    @Test
    void refuserSansMotifOuAvecMotifTropLongRenvoie400SansRienModifier() {
        quandAdmin();

        assertThatThrownBy(() -> service.verifier(principalAdmin, 30L,
                new VerificationPeriodeRequete(StatutVerification.REFUSE, null)))
                .isInstanceOf(RequeteInvalideException.class)
                .hasMessage("Le motif du refus est obligatoire.");
        assertThatThrownBy(() -> service.verifier(principalAdmin, 30L,
                new VerificationPeriodeRequete(StatutVerification.REFUSE, "   ")))
                .isInstanceOf(RequeteInvalideException.class)
                .hasMessage("Le motif du refus est obligatoire.");
        assertThatThrownBy(() -> service.verifier(principalAdmin, 30L,
                new VerificationPeriodeRequete(StatutVerification.REFUSE, "a".repeat(501))))
                .isInstanceOf(RequeteInvalideException.class)
                .hasMessage("Le motif du refus ne doit pas dépasser 500 caractères.");
        verifyNoInteractions(periodeParcoursDepot, serviceEmail);
    }

    @Test
    void decisionAbsenteOuInvalideRenvoie400() {
        quandAdmin();

        assertThatThrownBy(() -> service.verifier(principalAdmin, 30L, null))
                .isInstanceOf(RequeteInvalideException.class)
                .hasMessage("La vérification est obligatoire.");
        assertThatThrownBy(() -> service.verifier(principalAdmin, 30L,
                new VerificationPeriodeRequete(null, null)))
                .isInstanceOf(RequeteInvalideException.class)
                .hasMessage("La vérification est obligatoire.");
        assertThatThrownBy(() -> service.verifier(principalAdmin, 30L,
                new VerificationPeriodeRequete(StatutVerification.EN_ATTENTE, null)))
                .isInstanceOf(RequeteInvalideException.class)
                .hasMessage("La décision doit être VALIDE ou REFUSE.");
        assertThatThrownBy(() -> service.verifier(principalAdmin, null,
                new VerificationPeriodeRequete(StatutVerification.VALIDE, null)))
                .isInstanceOf(RequeteInvalideException.class)
                .hasMessage("L'identifiant de la période est obligatoire.");
        verifyNoInteractions(periodeParcoursDepot, serviceEmail);
    }

    @Test
    void verifierUnePeriodeInconnueRenvoie404() {
        quandAdmin();
        when(periodeParcoursDepot.findByIdAvecParcours(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.verifier(principalAdmin, 999L,
                new VerificationPeriodeRequete(StatutVerification.VALIDE, null)))
                .isInstanceOf(RessourceIntrouvableException.class)
                .hasMessage("Période introuvable.");
        verify(periodeParcoursDepot, never()).saveAndFlush(any());
        verifyNoInteractions(serviceEmail);
    }

    @Test
    void verifierUnePeriodeDejaValideeOuRefuseeRenvoie409() {
        quandAdmin();
        Utilisateur awa = participant(1L, "awa@exemple.com");
        Parcours parcours = avecId(new Parcours(awa, formation(10L, "Développement web")), 20L);
        PeriodeParcours dejaValidee = periode(parcours, 30L, null, null,
                StatutParcours.EN_COURS, StatutVerification.VALIDE);
        PeriodeParcours dejaRefusee = periode(parcours, 31L, null, null,
                StatutParcours.EN_COURS, StatutVerification.REFUSE);
        when(periodeParcoursDepot.findByIdAvecParcours(30L)).thenReturn(Optional.of(dejaValidee));
        when(periodeParcoursDepot.findByIdAvecParcours(31L)).thenReturn(Optional.of(dejaRefusee));

        assertThatThrownBy(() -> service.verifier(principalAdmin, 30L,
                new VerificationPeriodeRequete(StatutVerification.REFUSE, "Motif.")))
                .isInstanceOf(ConflitException.class)
                .hasMessage("Cette période a déjà été vérifiée.");
        assertThatThrownBy(() -> service.verifier(principalAdmin, 31L,
                new VerificationPeriodeRequete(StatutVerification.VALIDE, null)))
                .isInstanceOf(ConflitException.class)
                .hasMessage("Cette période a déjà été vérifiée.");
        assertThat(dejaValidee.getVerification()).isEqualTo(StatutVerification.VALIDE);
        assertThat(dejaRefusee.getVerification()).isEqualTo(StatutVerification.REFUSE);
        verify(periodeParcoursDepot, never()).saveAndFlush(any());
        verifyNoInteractions(serviceEmail);
    }

    @Test
    void participantQuiEssaieDeVerifierRecoit403SansAucuneModification() {
        when(serviceUtilisateurConnecte.administrateur(principalAwa))
                .thenThrow(new AccesRefuseException(
                        "Accès refusé : cette action est réservée à un administrateur."));

        assertThatThrownBy(() -> service.verifier(principalAwa, 30L,
                new VerificationPeriodeRequete(StatutVerification.VALIDE, null)))
                .isInstanceOf(AccesRefuseException.class)
                .hasMessage("Accès refusé : cette action est réservée à un administrateur.");
        verifyNoInteractions(periodeParcoursDepot, serviceEmail);
    }

    // ---------- Outils ----------

    private void quandAdmin() {
        when(serviceUtilisateurConnecte.administrateur(principalAdmin)).thenReturn(admin);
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
