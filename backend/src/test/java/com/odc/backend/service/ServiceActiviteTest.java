package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

import com.odc.backend.depot.UtilisateurDepot;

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

    @Test
    void lEcritureNeSeFaitQueSiLaDerniereDateDePlusDUneMinute() {
        service.enregistrer("awa@exemple.com");

        LocalDateTime maintenant = LocalDateTime.of(2026, 3, 2, 10, 0);
        verify(depot).enregistrerActivite("awa@exemple.com", maintenant, maintenant.minusMinutes(1));
    }
}
