package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import com.odc.backend.depot.CategoriePublicationDepot;
import com.odc.backend.depot.CommentaireDepot;
import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.MembreGroupeDepot;
import com.odc.backend.depot.PublicationDepot;
import com.odc.backend.depot.PublicationEnregistreeDepot;
import com.odc.backend.depot.ReactionPublicationDepot;
import com.odc.backend.dto.PublicationRequete;
import com.odc.backend.entite.CategoriePublication;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Groupe;
import com.odc.backend.entite.MembreGroupe;
import com.odc.backend.entite.MembreGroupeId;
import com.odc.backend.entite.Publication;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.RoleGroupe;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.TypeImage;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.AccesRefuseException;
import com.odc.backend.exception.RequeteInvalideException;

/** Règles des publications : droits de publication et de suppression, pièce jointe unique, formats d'image. */
@ExtendWith(MockitoExtension.class)
class ServicePublicationsTest {

    @Mock
    private PublicationDepot publicationDepot;
    @Mock
    private CategoriePublicationDepot categorieDepot;
    @Mock
    private ReactionPublicationDepot reactionDepot;
    @Mock
    private PublicationEnregistreeDepot enregistrementDepot;
    @Mock
    private GroupeDepot groupeDepot;
    @Mock
    private MembreGroupeDepot membreGroupeDepot;
    @Mock
    private ServiceAnnuaire serviceAnnuaire;
    @Mock
    private StockageImagesPublications stockageImages;
    @Mock
    private ApplicationEventPublisher publication;
    @Mock
    private CommentaireDepot commentaireDepot;
    @Mock
    private ServiceMentions serviceMentions;
    @Mock
    private ServiceSondages serviceSondages;

    private ServicePublications service;
    private Utilisateur awa;
    private Groupe groupe;
    private CategoriePublication entraide;
    private CategoriePublication annonces;

    @BeforeEach
    void creerService() {
        service = new ServicePublications(publicationDepot, categorieDepot, reactionDepot, enregistrementDepot,
                groupeDepot, membreGroupeDepot, serviceAnnuaire, stockageImages, publication,
                Clock.fixed(Instant.parse("2027-01-10T10:00:00Z"), ZoneOffset.UTC), commentaireDepot, serviceMentions,
                serviceSondages, org.mockito.Mockito.mock(ServiceJournalAdmin.class),
                org.mockito.Mockito.mock(StockagePdfPublications.class));
        awa = new Utilisateur("Traoré", "Awa", "awa@exemple.com", Role.PARTICIPANT, StatutCompte.ACTIF);
        ReflectionTestUtils.setField(awa, "id", 5L);
        groupe = new Groupe(new Formation("Développement web"), "Full Stack 2026", null, LocalDateTime.now());
        ReflectionTestUtils.setField(groupe, "id", 10L);
        entraide = new CategoriePublication("Entraide", 2, false);
        ReflectionTestUtils.setField(entraide, "id", 2L);
        annonces = new CategoriePublication("Annonces ODC", 1, true);
        ReflectionTestUtils.setField(annonces, "id", 1L);
    }

    private static PublicationRequete requete(Long categorieId, Long groupeId, String lien) {
        return new PublicationRequete(categorieId, groupeId, null, "Bonjour", lien, null);
    }

    @Test
    void unParticipantNePublieQuePourUnGroupe() {
        assertThatThrownBy(() -> service.creer(awa, requete(2L, null, null), null))
                .isInstanceOf(AccesRefuseException.class);
        verify(publicationDepot, never()).save(any());
    }

    @Test
    void uneCategorieReserveeEstRefuseeAuParticipant() {
        when(groupeDepot.findById(10L)).thenReturn(Optional.of(groupe));
        when(membreGroupeDepot.existsById(new MembreGroupeId(10L, 5L))).thenReturn(true);
        when(categorieDepot.findById(1L)).thenReturn(Optional.of(annonces));

        assertThatThrownBy(() -> service.creer(awa, requete(1L, 10L, null), null))
                .isInstanceOf(AccesRefuseException.class)
                .hasMessageContaining("Annonces ODC");
    }

    @Test
    void uneImageEtUnLienEnsembleSontRefusesAvantDeStockerLImage() {
        when(groupeDepot.findById(10L)).thenReturn(Optional.of(groupe));
        when(membreGroupeDepot.existsById(new MembreGroupeId(10L, 5L))).thenReturn(true);
        when(categorieDepot.findById(2L)).thenReturn(Optional.of(entraide));
        MockMultipartFile image = new MockMultipartFile("image", "a.png", "image/png", new byte[] { 1 });

        assertThatThrownBy(() -> service.creer(awa, requete(2L, 10L, "https://exemple.com"), image))
                .isInstanceOf(RequeteInvalideException.class);
        verifyNoInteractions(stockageImages);
    }

    @Test
    void unIntervenantNePeutPasSupprimerLaPublicationDUnAutre() {
        Utilisateur auteur = new Utilisateur("Sawadogo", "Moussa", "m@exemple.com", Role.PARTICIPANT,
                StatutCompte.ACTIF);
        ReflectionTestUtils.setField(auteur, "id", 6L);
        Publication publicationDuGroupe = new Publication(auteur, groupe, LocalDateTime.now());
        when(publicationDepot.trouverVisible(30L, 5L, false)).thenReturn(Optional.of(publicationDuGroupe));
        when(membreGroupeDepot.findById(new MembreGroupeId(10L, 5L)))
                .thenReturn(Optional.of(new MembreGroupe(groupe, awa, RoleGroupe.INTERVENANT, LocalDateTime.now())));

        assertThatThrownBy(() -> service.supprimer(awa, 30L)).isInstanceOf(AccesRefuseException.class);
        verify(publicationDepot, never()).delete(any());
    }

    @Test
    void lEtagDeLImageEstSonNomAleatoire() {
        Publication avecImage = new Publication(awa, groupe, LocalDateTime.now());
        avecImage.attacherImage("photo.png", TypeImage.PNG, 12, "3f2a9c1e-image.png");

        assertThat(ServicePublications.etagImage(avecImage)).isEqualTo("3f2a9c1e-image");
    }

    @Test
    void reconnaitLesFormatsDImageSurLeContenu() {
        assertThat(StockageImagesPublications.detecterType(
                new byte[] { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A })).isEqualTo(TypeImage.PNG);
        assertThat(StockageImagesPublications.detecterType(new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0 }))
                .isEqualTo(TypeImage.JPG);
        assertThat(StockageImagesPublications.detecterType(
                "RIFF\0\0\0\0WEBPVP8 ".getBytes(StandardCharsets.ISO_8859_1))).isEqualTo(TypeImage.WEBP);
        assertThat(StockageImagesPublications.detecterType(
                "RIFF\0\0\0\0WAVEfmt ".getBytes(StandardCharsets.ISO_8859_1))).isNull();
        assertThat(StockageImagesPublications.detecterType("%PDF-1.7".getBytes(StandardCharsets.US_ASCII)))
                .isNull();
    }
}
