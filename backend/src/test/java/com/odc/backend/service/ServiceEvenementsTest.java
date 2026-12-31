package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import com.odc.backend.depot.EvenementDepot;
import com.odc.backend.depot.GroupeDepot;
import com.odc.backend.depot.InscriptionEvenementDepot;
import com.odc.backend.depot.MembreGroupeDepot;
import com.odc.backend.dto.EvenementRequete;
import com.odc.backend.entite.Evenement;
import com.odc.backend.entite.FormatEvenement;
import com.odc.backend.entite.InscriptionEvenementId;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.TypeEvenement;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.ConflitException;
import com.odc.backend.exception.RequeteInvalideException;
import com.odc.backend.exception.RessourceIntrouvableException;

/** Règles des événements : contrôles de création, inscription et désinscription. */
@ExtendWith(MockitoExtension.class)
class ServiceEvenementsTest {

    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2027, 1, 10, 10, 0);

    @Mock
    private EvenementDepot evenementDepot;
    @Mock
    private InscriptionEvenementDepot inscriptionDepot;
    @Mock
    private GroupeDepot groupeDepot;
    @Mock
    private MembreGroupeDepot membreGroupeDepot;
    @Mock
    private ApplicationEventPublisher publication;

    private ServiceEvenements service;
    private Utilisateur admin;
    private Utilisateur awa;

    @BeforeEach
    void creerService() {
        Clock horloge = Clock.fixed(Instant.parse("2027-01-10T10:00:00Z"), ZoneOffset.UTC);
        service = new ServiceEvenements(evenementDepot, inscriptionDepot, groupeDepot, membreGroupeDepot,
                publication, horloge, org.mockito.Mockito.mock(ServiceJournalAdmin.class));
        admin = utilisateur(1, Role.ADMIN);
        awa = utilisateur(5, Role.PARTICIPANT);
    }

    private static Utilisateur utilisateur(long id, Role role) {
        Utilisateur utilisateur = new Utilisateur("Traoré", "Awa", "u" + id + "@exemple.com", role,
                StatutCompte.ACTIF);
        ReflectionTestUtils.setField(utilisateur, "id", id);
        return utilisateur;
    }

    private static EvenementRequete requete(FormatEvenement format, String lieu, String lien,
            LocalDateTime debut, LocalDateTime fin) {
        return new EvenementRequete("Atelier", null, TypeEvenement.ATELIER, debut, fin, format, lieu, lien, null,
                null, null);
    }

    private Evenement evenement(LocalDateTime debut, Integer places) {
        Evenement evenement = new Evenement(admin, MAINTENANT);
        ReflectionTestUtils.setField(evenement, "id", 20L);
        evenement.setTitre("Atelier");
        evenement.setType(TypeEvenement.ATELIER);
        evenement.setDebut(debut);
        evenement.setFin(debut.plusHours(2));
        evenement.setFormat(FormatEvenement.EN_LIGNE);
        evenement.setLienVisio("https://visio.exemple.com");
        evenement.setPlaces(places);
        return evenement;
    }

    // ---------------------------------------------------------- création

    @Test
    void refuseUneFinAvantLeDebut() {
        assertThatThrownBy(() -> service.creer(admin, requete(FormatEvenement.PRESENTIEL, "ODC Dakar", null,
                MAINTENANT.plusDays(2), MAINTENANT.plusDays(1))))
                .isInstanceOf(RequeteInvalideException.class)
                .hasMessage("La fin de l'événement doit être après son début.");
        verify(evenementDepot, never()).save(any());
    }

    @Test
    void exigeLeLieuEnPresentielEtLeLienHttpsEnLigne() {
        LocalDateTime debut = MAINTENANT.plusDays(1);
        assertThatThrownBy(() -> service.creer(admin,
                requete(FormatEvenement.PRESENTIEL, "  ", null, debut, debut.plusHours(1))))
                .hasMessage("Le lieu est obligatoire pour un événement en présentiel.");
        assertThatThrownBy(() -> service.creer(admin,
                requete(FormatEvenement.EN_LIGNE, null, null, debut, debut.plusHours(1))))
                .hasMessage("Le lien Visio est obligatoire pour un événement en ligne.");
        assertThatThrownBy(() -> service.creer(admin,
                requete(FormatEvenement.EN_LIGNE, null, "http://visio.exemple.com", debut, debut.plusHours(1))))
                .hasMessage("Le lien Visio doit être une adresse https valide.");
    }

    @Test
    void refuseUnGroupeInexistant() {
        LocalDateTime debut = MAINTENANT.plusDays(1);
        when(groupeDepot.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.creer(admin, new EvenementRequete("Atelier", null, TypeEvenement.ATELIER,
                debut, debut.plusHours(1), FormatEvenement.PRESENTIEL, "ODC Dakar", null, null, 99L, List.of())))
                .isInstanceOf(RessourceIntrouvableException.class);
    }

    // ---------------------------------------------------------- inscription

    @Test
    void refuseLInscriptionQuandLaDernierePlaceEstPrise() {
        Evenement atelier = evenement(MAINTENANT.plusDays(1), 3);
        when(evenementDepot.trouverVisible(20L, 5L, false)).thenReturn(Optional.of(atelier));
        when(evenementDepot.trouverPourInscription(20L)).thenReturn(Optional.of(atelier));
        when(inscriptionDepot.existsById(new InscriptionEvenementId(20L, 5L))).thenReturn(false);
        when(inscriptionDepot.countByIdEvenementId(20L)).thenReturn(3L);

        assertThatThrownBy(() -> service.inscrire(awa, 20L))
                .isInstanceOf(ConflitException.class)
                .hasMessage("L'événement est complet.");
        verify(inscriptionDepot, never()).saveAndFlush(any());
        verify(publication, never()).publishEvent(any(Object.class));
    }

    @Test
    void inscritEtPublieLEvenementPourLesFuturesNotifications() {
        Evenement atelier = evenement(MAINTENANT.plusDays(1), null);
        when(evenementDepot.trouverVisible(20L, 5L, false)).thenReturn(Optional.of(atelier));
        when(evenementDepot.trouverPourInscription(20L)).thenReturn(Optional.of(atelier));
        when(inscriptionDepot.existsById(new InscriptionEvenementId(20L, 5L))).thenReturn(false, true);

        ServiceEvenements.ResultatInscription resultat = service.inscrire(awa, 20L);

        assertThat(resultat.nouvelle()).isTrue();
        assertThat(resultat.evenement().inscrit()).isTrue();
        assertThat(resultat.evenement().lienVisio()).isEqualTo("https://visio.exemple.com");
        verify(publication).publishEvent(new InscriptionEvenementConfirmee(20L, 5L));
    }

    @Test
    void refuseLaDesinscriptionUneFoisCommence() {
        Evenement commence = evenement(MAINTENANT.minusMinutes(5), null);
        when(evenementDepot.trouverVisible(20L, 5L, false)).thenReturn(Optional.of(commence));
        when(inscriptionDepot.existsById(new InscriptionEvenementId(20L, 5L))).thenReturn(true);

        assertThatThrownBy(() -> service.desinscrire(awa, 20L)).isInstanceOf(ConflitException.class);
        verify(inscriptionDepot, never()).deleteById(any());
    }

    @Test
    void unEvenementInvisibleRepond404() {
        when(evenementDepot.trouverVisible(20L, 5L, false)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.detail(awa, 20L))
                .isInstanceOf(RessourceIntrouvableException.class)
                .hasMessage("Événement introuvable.");
    }
}
