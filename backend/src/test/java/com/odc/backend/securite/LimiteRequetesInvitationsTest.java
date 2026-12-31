package com.odc.backend.securite;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import com.odc.backend.entite.EtatLienInvitation;
import com.odc.backend.entite.LienInvitation;
import com.odc.backend.entite.StatutParcours;
import com.odc.backend.entite.TypeLienInvitation;

/** Limite par adresse IP (fenêtre d'une minute, mémoire bornée), adresse du visiteur et état d'un lien. */
class LimiteRequetesInvitationsTest {

    /** Horloge réglable à la main. */
    private static final class Horloge extends Clock {
        private Instant maintenant = Instant.parse("2027-01-10T10:00:00Z");

        @Override
        public Instant instant() {
            return maintenant;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }

    private final Horloge horloge = new Horloge();
    private final AdresseClient adresseClient = new AdresseClient("172.16.0.0/12");
    private final LimiteRequetesInvitations limite = new LimiteRequetesInvitations(adresseClient, null, horloge, 3);

    @Test
    void auDelaDeLaLimiteIlFautAttendreLaFinDeLaMinute() {
        assertThat(limite.compter("198.51.100.1")).isZero();
        assertThat(limite.compter("198.51.100.1")).isZero();
        assertThat(limite.compter("198.51.100.1")).isZero();
        horloge.maintenant = horloge.maintenant.plusSeconds(20);
        assertThat(limite.compter("198.51.100.1")).isEqualTo(40);
        assertThat(limite.compter("198.51.100.2")).isZero();

        horloge.maintenant = horloge.maintenant.plusSeconds(41);
        assertThat(limite.compter("198.51.100.1")).isZero();
    }

    @Test
    void laMemoireEstBorneeEtLesVieillesAdressesEffacees() {
        for (int i = 0; i < LimiteRequetesInvitations.ADRESSES_MAX; i++) {
            limite.compter("10.0." + (i / 250) + "." + (i % 250));
        }
        assertThat(limite.nombreDAdresses()).isEqualTo(LimiteRequetesInvitations.ADRESSES_MAX);
        // Mémoire pleine d'adresses récentes : une nouvelle adresse est refusée
        assertThat(limite.compter("198.51.100.9")).isPositive();

        // Une minute plus tard, les anciennes fenêtres sont effacées
        horloge.maintenant = horloge.maintenant.plus(Duration.ofMinutes(1));
        assertThat(limite.compter("198.51.100.9")).isZero();
        assertThat(limite.nombreDAdresses()).isEqualTo(1);
    }

    @Test
    void xRealIpNEstLuQueDepuisLeReseauDeNginx() {
        MockHttpServletRequest exterieur = new MockHttpServletRequest();
        exterieur.setRemoteAddr("203.0.113.5");
        exterieur.addHeader("X-Real-IP", "10.1.2.3");
        exterieur.addHeader("X-Forwarded-For", "1.2.3.4");
        assertThat(adresseClient.de(exterieur)).isEqualTo("203.0.113.5");

        MockHttpServletRequest depuisNginx = new MockHttpServletRequest();
        depuisNginx.setRemoteAddr("172.18.0.5");
        depuisNginx.addHeader("X-Real-IP", "198.51.100.7");
        depuisNginx.addHeader("X-Forwarded-For", "1.2.3.4, 198.51.100.7");
        assertThat(adresseClient.de(depuisNginx)).isEqualTo("198.51.100.7");

        assertThat(adresseClient.estDeConfiance("172.31.255.255")).isTrue();
        assertThat(adresseClient.estDeConfiance("172.32.0.1")).isFalse();
        assertThat(adresseClient.estDeConfiance("127.0.0.1")).isFalse();
    }

    @Test
    void lEtatDUnLienSuitLOrdreRevoqueExpireEpuise() {
        LocalDateTime maintenant = LocalDateTime.of(2027, 1, 10, 10, 0);
        LienInvitation lien = new LienInvitation("h", "abc", null, StatutParcours.EN_COURS, TypeLienInvitation.CAMPAGNE,
                maintenant.plusDays(1), 1, null, null, maintenant);
        assertThat(lien.etat(maintenant)).isEqualTo(EtatLienInvitation.ACTIF);
        lien.compterUneUtilisation();
        assertThat(lien.etat(maintenant)).isEqualTo(EtatLienInvitation.EPUISE);
        assertThat(lien.etat(maintenant.plusDays(2))).isEqualTo(EtatLienInvitation.EXPIRE);
        lien.revoquer(maintenant);
        assertThat(lien.etat(maintenant.plusDays(2))).isEqualTo(EtatLienInvitation.REVOQUE);
    }
}
