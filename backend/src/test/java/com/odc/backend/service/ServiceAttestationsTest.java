package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.time.LocalDate;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;

import com.odc.backend.depot.AttestationDepot;
import com.odc.backend.depot.PeriodeParcoursDepot;
import com.odc.backend.entite.Attestation;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Parcours;
import com.odc.backend.entite.PeriodeParcours;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.StatutParcours;
import com.odc.backend.entite.TypeFichier;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.AccesRefuseException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;
import com.odc.backend.service.ServiceAttestations.TelechargementAttestation;

/**
 * Telechargement protege des attestations (US 10, RG 15, tache 5), sans base
 * de donnees.
 */
@ExtendWith(MockitoExtension.class)
class ServiceAttestationsTest {

    @Mock
    private ServiceUtilisateurConnecte serviceUtilisateurConnecte;
    @Mock
    private PeriodeParcoursDepot periodeParcoursDepot;
    @Mock
    private AttestationDepot attestationDepot;
    @Mock
    private StockageAttestations stockageAttestations;

    private ServiceAttestations service;
    private final Principal principalAwa = () -> "awa@exemple.com";
    private final Principal principalAutre = () -> "autre@exemple.com";
    private final Principal principalAdmin = () -> "admin@odc.bf";

    @BeforeEach
    void creerService() {
        service = new ServiceAttestations(serviceUtilisateurConnecte, periodeParcoursDepot, attestationDepot,
                stockageAttestations);
    }

    @Test
    void leProprietaireTelechargeSonAttestationPdfAvecSonNomDOrigine() throws Exception {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        PeriodeParcours periode = periodeDe(awa, 30L);
        Attestation attestation = new Attestation(periode, "mon attestation.pdf", TypeFichier.PDF, 999L,
                "uuid.pdf");
        byte[] contenu = "%PDF-1.7\ncontenu".getBytes(StandardCharsets.ISO_8859_1);
        when(serviceUtilisateurConnecte.utilisateur(principalAwa)).thenReturn(awa);
        when(periodeParcoursDepot.findByIdAvecParcours(30L)).thenReturn(Optional.of(periode));
        when(attestationDepot.findByPeriodeId(30L)).thenReturn(Optional.of(attestation));
        when(stockageAttestations.charger("uuid.pdf")).thenReturn(new ByteArrayResource(contenu));

        TelechargementAttestation telechargement = service.telecharger(principalAwa, 30L);

        assertThat(telechargement.nomFichier()).isEqualTo("mon attestation.pdf");
        assertThat(telechargement.typeContenu()).isEqualTo(MediaType.APPLICATION_PDF);
        assertThat(telechargement.taille()).isEqualTo(contenu.length);
        assertThat(telechargement.fichier().getContentAsByteArray()).isEqualTo(contenu);
    }

    @Test
    void unAdministrateurTelechargeLAttestationDeNImporteQuelParticipant() throws Exception {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        Utilisateur admin = new Utilisateur("Traoré", "ODC", "admin@odc.bf", Role.ADMIN, StatutCompte.ACTIF);
        ReflectionTestUtils.setField(admin, "id", 99L);
        PeriodeParcours periode = periodeDe(awa, 30L);
        Attestation attestation = new Attestation(periode, "attestation.pdf", TypeFichier.PDF,
                contenuPdf().length, "uuid.pdf");
        when(serviceUtilisateurConnecte.utilisateur(principalAdmin)).thenReturn(admin);
        when(periodeParcoursDepot.findByIdAvecParcours(30L)).thenReturn(Optional.of(periode));
        when(attestationDepot.findByPeriodeId(30L)).thenReturn(Optional.of(attestation));
        when(stockageAttestations.charger("uuid.pdf"))
                .thenReturn(new ByteArrayResource(contenuPdf()));

        TelechargementAttestation telechargement = service.telecharger(principalAdmin, 30L);

        assertThat(telechargement.nomFichier()).isEqualTo("attestation.pdf");
        assertThat(telechargement.fichier().getContentAsByteArray()).isEqualTo(contenuPdf());
    }

    @Test
    void unAutreParticipantNePeutPasTelechargerLAttestationEtRecoit403() {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        Utilisateur autre = participant(2L, "autre@exemple.com");
        PeriodeParcours periode = periodeDe(awa, 30L);
        when(serviceUtilisateurConnecte.utilisateur(principalAutre)).thenReturn(autre);
        when(periodeParcoursDepot.findByIdAvecParcours(30L)).thenReturn(Optional.of(periode));

        assertThatThrownBy(() -> service.telecharger(principalAutre, 30L))
                .isInstanceOf(AccesRefuseException.class)
                .hasMessage("Accès refusé : vous n'êtes pas autorisé à consulter cette attestation.");
        verifyNoInteractions(attestationDepot, stockageAttestations);
    }

    @Test
    void telechargerUnePeriodeInconnueRenvoie404() {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        when(serviceUtilisateurConnecte.utilisateur(principalAwa)).thenReturn(awa);
        when(periodeParcoursDepot.findByIdAvecParcours(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.telecharger(principalAwa, 999L))
                .isInstanceOf(RessourceIntrouvableException.class)
                .hasMessage("Période introuvable.");
        verifyNoInteractions(attestationDepot, stockageAttestations);
    }

    @Test
    void telechargerSansIdentifiantDePeriodeRenvoie400() {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        when(serviceUtilisateurConnecte.utilisateur(principalAwa)).thenReturn(awa);

        assertThatThrownBy(() -> service.telecharger(principalAwa, null))
                .isInstanceOf(RequeteInvalideException.class)
                .hasMessage("L'identifiant de la période est obligatoire.");
        verifyNoInteractions(periodeParcoursDepot, attestationDepot, stockageAttestations);
    }

    @Test
    void telechargerSansUtilisateurConnecteRenvoie404() {
        when(serviceUtilisateurConnecte.utilisateur(null))
                .thenThrow(new RessourceIntrouvableException("Utilisateur connecté introuvable."));

        assertThatThrownBy(() -> service.telecharger(null, 30L))
                .isInstanceOf(RessourceIntrouvableException.class)
                .hasMessage("Utilisateur connecté introuvable.");
        verifyNoInteractions(periodeParcoursDepot, attestationDepot, stockageAttestations);
    }

    @Test
    void telechargerUnePeriodeSansAttestationRenvoie404() {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        PeriodeParcours periode = periodeDe(awa, 30L);
        when(serviceUtilisateurConnecte.utilisateur(principalAwa)).thenReturn(awa);
        when(periodeParcoursDepot.findByIdAvecParcours(30L)).thenReturn(Optional.of(periode));
        when(attestationDepot.findByPeriodeId(30L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.telecharger(principalAwa, 30L))
                .isInstanceOf(RessourceIntrouvableException.class)
                .hasMessage("Attestation introuvable.");
        verifyNoInteractions(stockageAttestations);
    }

    @Test
    void telechargerUneAttestationDontLeFichierManqueRenvoie404() {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        PeriodeParcours periode = periodeDe(awa, 30L);
        Attestation attestation = new Attestation(periode, "attestation.pdf", TypeFichier.PDF, 10L,
                "absent.pdf");
        when(serviceUtilisateurConnecte.utilisateur(principalAwa)).thenReturn(awa);
        when(periodeParcoursDepot.findByIdAvecParcours(30L)).thenReturn(Optional.of(periode));
        when(attestationDepot.findByPeriodeId(30L)).thenReturn(Optional.of(attestation));
        when(stockageAttestations.charger("absent.pdf"))
                .thenThrow(new RessourceIntrouvableException("Le fichier de l'attestation est introuvable."));

        assertThatThrownBy(() -> service.telecharger(principalAwa, 30L))
                .isInstanceOf(RessourceIntrouvableException.class)
                .hasMessage("Le fichier de l'attestation est introuvable.");
    }

    @Test
    void lesImagesJpgEtPngOntLeurTypeDeContenu() throws Exception {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        Formation web = new Formation("Développement web");
        ReflectionTestUtils.setField(web, "id", 10L);
        Parcours parcours = new Parcours(awa, web);
        ReflectionTestUtils.setField(parcours, "id", 20L);
        PeriodeParcours periodeJpg = parcours.ajouterPeriode(StatutParcours.TERMINEE,
                LocalDate.of(2024, 1, 8), LocalDate.of(2024, 6, 28), false);
        ReflectionTestUtils.setField(periodeJpg, "id", 30L);
        PeriodeParcours periodePng = parcours.ajouterPeriode(StatutParcours.TERMINEE,
                LocalDate.of(2025, 1, 6), LocalDate.of(2025, 6, 30), false);
        ReflectionTestUtils.setField(periodePng, "id", 31L);
        byte[] contenu = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00 };
        when(serviceUtilisateurConnecte.utilisateur(principalAwa)).thenReturn(awa);
        when(periodeParcoursDepot.findByIdAvecParcours(30L)).thenReturn(Optional.of(periodeJpg));
        when(periodeParcoursDepot.findByIdAvecParcours(31L)).thenReturn(Optional.of(periodePng));
        when(attestationDepot.findByPeriodeId(30L)).thenReturn(Optional.of(new Attestation(periodeJpg,
                "photo.jpg", TypeFichier.JPG, contenu.length, "jpg.jpg")));
        when(attestationDepot.findByPeriodeId(31L)).thenReturn(Optional.of(new Attestation(periodePng,
                "capture.png", TypeFichier.PNG, contenu.length, "png.png")));
        when(stockageAttestations.charger("jpg.jpg")).thenReturn(new ByteArrayResource(contenu));
        when(stockageAttestations.charger("png.png")).thenReturn(new ByteArrayResource(contenu));

        assertThat(service.telecharger(principalAwa, 30L).typeContenu()).isEqualTo(MediaType.IMAGE_JPEG);
        assertThat(service.telecharger(principalAwa, 31L).typeContenu()).isEqualTo(MediaType.IMAGE_PNG);
    }

    @Test
    void leNomDeTelechargementEstNettoyeEtUnNomVideEstRemplace() {
        Utilisateur awa = participant(1L, "awa@exemple.com");
        Formation web = new Formation("Développement web");
        ReflectionTestUtils.setField(web, "id", 10L);
        Parcours parcours = new Parcours(awa, web);
        ReflectionTestUtils.setField(parcours, "id", 20L);
        PeriodeParcours periode = parcours.ajouterPeriode(StatutParcours.TERMINEE, null, null, false);
        ReflectionTestUtils.setField(periode, "id", 30L);

        Attestation avecChemin = new Attestation(periode, "../dossier/\r\n\"attestation\".pdf",
                TypeFichier.PDF, 10L, "a.pdf");
        Attestation sansNom = new Attestation(periode, null, TypeFichier.PNG, 10L, "b.png");
        Attestation nomInvalide = new Attestation(periode, "..", TypeFichier.JPG, 10L, "c.jpg");

        assertThat(ServiceAttestations.nomTelechargement(avecChemin)).isEqualTo("attestation.pdf");
        assertThat(ServiceAttestations.nomTelechargement(sansNom)).isEqualTo("attestation.png");
        assertThat(ServiceAttestations.nomTelechargement(nomInvalide)).isEqualTo("attestation.jpg");
    }

    // ---------- Outils ----------

    private static byte[] contenuPdf() {
        return "%PDF-1.7\ncontenu".getBytes(StandardCharsets.ISO_8859_1);
    }

    private Utilisateur participant(Long id, String email) {
        Utilisateur utilisateur = new Utilisateur("Kaboré", "Awa", email, Role.PARTICIPANT,
                StatutCompte.ACTIF);
        ReflectionTestUtils.setField(utilisateur, "id", id);
        return utilisateur;
    }

    private PeriodeParcours periodeDe(Utilisateur proprietaire, Long periodeId) {
        Formation web = new Formation("Développement web");
        ReflectionTestUtils.setField(web, "id", 10L);
        Parcours parcours = new Parcours(proprietaire, web);
        ReflectionTestUtils.setField(parcours, "id", 20L);
        PeriodeParcours periode = parcours.ajouterPeriode(StatutParcours.TERMINEE,
                LocalDate.of(2025, 1, 6), LocalDate.of(2025, 6, 30), false);
        ReflectionTestUtils.setField(periode, "id", periodeId);
        return periode;
    }
}
