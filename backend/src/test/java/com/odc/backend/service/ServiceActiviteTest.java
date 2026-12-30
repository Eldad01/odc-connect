package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.DureeInactivite;
import com.odc.backend.dto.UniteInactivite;

/** Règles du statut « en ligne » : 2 minutes, une écriture par minute au plus. */
class ServiceActiviteTest {

    private final HorlogeReglable horloge = new HorlogeReglable(Instant.parse("2026-03-02T10:00:00Z"));
    private final UtilisateurDepot depot = mock(UtilisateurDepot.class);
    private final ServiceActivite service = new ServiceActivite(depot, horloge);

    @Test
    void enLigneMoinsDeDeuxMinutesApresLaDerniereActivite() {
        LocalDateTime activite = LocalDateTime.now(horloge);

        horloge.avancer(Duration.ofSeconds(119));
        assertThat(service.estEnLigne(activite)).isTrue();

        horloge.avancer(Duration.ofSeconds(1));
        assertThat(service.estEnLigne(activite)).isFalse();
    }

    @Test
    void jamaisEnLigneSansActivite() {
        assertThat(service.estEnLigne(null)).isFalse();
    }

    // ---- Durée d'inactivité affichée dans l'annuaire, arrondie vers le bas

    private DureeInactivite inactifDepuis(Duration ecoule) {
        return service.inactifDepuis(LocalDateTime.now(horloge).minus(ecoule));
    }

    @Test
    void inactiviteEnMinutesSousUneHeure() {
        assertThat(inactifDepuis(Duration.ofMinutes(59)))
                .isEqualTo(new DureeInactivite(59, UniteInactivite.MINUTES));
        assertThat(inactifDepuis(Duration.ofMinutes(2)))
                .isEqualTo(new DureeInactivite(2, UniteInactivite.MINUTES));
        assertThat(inactifDepuis(Duration.ofMinutes(59).plusSeconds(59)))
                .isEqualTo(new DureeInactivite(59, UniteInactivite.MINUTES));
    }

    @Test
    void inactiviteEnHeuresSousVingtQuatreHeures() {
        assertThat(inactifDepuis(Duration.ofHours(1)))
                .isEqualTo(new DureeInactivite(1, UniteInactivite.HEURES));
        assertThat(inactifDepuis(Duration.ofHours(23).plusMinutes(59)))
                .isEqualTo(new DureeInactivite(23, UniteInactivite.HEURES));
    }

    @Test
    void inactiviteEnJoursAPartirDeVingtQuatreHeures() {
        assertThat(inactifDepuis(Duration.ofHours(24)))
                .isEqualTo(new DureeInactivite(1, UniteInactivite.JOURS));
        assertThat(inactifDepuis(Duration.ofDays(356)))
                .isEqualTo(new DureeInactivite(356, UniteInactivite.JOURS));
    }

    @Test
    void aucuneInactiviteSiEnLigneOuJamaisActif() {
        assertThat(inactifDepuis(Duration.ofMinutes(1))).isNull();
        assertThat(inactifDepuis(Duration.ofSeconds(119))).isNull();
        assertThat(service.inactifDepuis(null)).isNull();
    }

    @Test
    void lEcritureNeSeFaitQueSiLaDerniereDateDePlusDUneMinute() {
        service.enregistrer("awa@exemple.com");

        LocalDateTime maintenant = LocalDateTime.of(2026, 3, 2, 10, 0);
        verify(depot).enregistrerActivite("awa@exemple.com", maintenant, maintenant.minusMinutes(1));
    }

    @Test
    void dansLaMinuteQuiSuitAucuneRequeteNEstEnvoyeeALaBase() {
        service.enregistrer("awa@exemple.com", 7L);
        horloge.avancer(Duration.ofSeconds(30));
        service.enregistrer("awa@exemple.com", 7L);
        horloge.avancer(Duration.ofSeconds(29));
        service.enregistrer("awa@exemple.com", 7L);

        verify(depot, times(1)).enregistrerActivite(any(), any(), any());
    }

    @Test
    void apresUneMinuteLActiviteEstDeNouveauEcrite() {
        service.enregistrer("awa@exemple.com", 7L);
        horloge.avancer(Duration.ofSeconds(61));
        service.enregistrer("awa@exemple.com", 7L);

        LocalDateTime maintenant = LocalDateTime.of(2026, 3, 2, 10, 1, 1);
        verify(depot, times(2)).enregistrerActivite(any(), any(), any());
        verify(depot).enregistrerActivite("awa@exemple.com", maintenant, maintenant.minusMinutes(1));
    }

    @Test
    void chaqueCompteASaPropreMinute() {
        service.enregistrer("awa@exemple.com", 7L);
        service.enregistrer("ben@exemple.com", 8L);

        verify(depot, times(2)).enregistrerActivite(any(), any(), any());
    }

    @Test
    void sansIdentifiantDansLeJetonLaBaseDecideSeule() {
        service.enregistrer("awa@exemple.com");
        service.enregistrer("awa@exemple.com");

        verify(depot, times(2)).enregistrerActivite(any(), any(), any());
    }
}
