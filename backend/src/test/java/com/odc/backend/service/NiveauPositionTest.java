package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

import com.odc.backend.dto.DureeInactivite;
import com.odc.backend.dto.UniteInactivite;
import com.odc.backend.entite.NiveauPosition;
import com.odc.backend.entite.PartagePosition;

/** Lot 12 : arrondi par niveau, changement de niveau, libellé de zone et âge de la position. */
class NiveauPositionTest {

    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2026, 12, 31, 10, 0);

    @Test
    void chaqueNiveauArronditSurSaGrille() {
        // Ouagadougou, position exacte 12.371234, -1.523456
        assertThat(NiveauPosition.QUARTIER.arrondir(12.371234)).isEqualTo(12.37);
        assertThat(NiveauPosition.QUARTIER.arrondir(-1.523456)).isEqualTo(-1.52);
        assertThat(NiveauPosition.VILLE.arrondir(12.371234)).isEqualTo(12.4);
        assertThat(NiveauPosition.VILLE.arrondir(-1.523456)).isEqualTo(-1.5);
        assertThat(NiveauPosition.PAYS.arrondir(12.371234)).isEqualTo(12.0);
        assertThat(NiveauPosition.PAYS.arrondir(-1.523456)).isEqualTo(-2.0);
        assertThat(NiveauPosition.CONTINENT.arrondir(12.371234)).isEqualTo(10.0);
        assertThat(NiveauPosition.CONTINENT.arrondir(-1.523456)).isEqualTo(0.0);
    }

    @Test
    void lArrondiResteDansLesBornes() {
        for (NiveauPosition niveau : NiveauPosition.values()) {
            assertThat(niveau.arrondir(90)).isEqualTo(90.0);
            assertThat(niveau.arrondir(-90)).isEqualTo(-90.0);
            assertThat(niveau.arrondir(180)).isEqualTo(180.0);
            assertThat(niveau.arrondir(-180)).isEqualTo(-180.0);
            assertThat(niveau.arrondir(89.999)).isBetween(-90.0, 90.0);
        }
    }

    @Test
    void placerNeGardeQueLePointArrondiEtSignaleUnChangement() {
        PartagePosition partage = new PartagePosition(1L, MAINTENANT);
        assertThat(partage.placer(12.371234, -1.523456, NiveauPosition.VILLE, MAINTENANT)).isTrue();
        assertThat(partage.getLatitude()).isEqualTo(12.4);
        assertThat(partage.getLongitude()).isEqualTo(-1.5);
        assertThat(partage.getPrecisionMetres()).isNull();
        // Quelques mètres plus loin : même point arrondi, rien ne change pour la carte.
        assertThat(partage.placer(12.372, -1.524, NiveauPosition.VILLE, MAINTENANT.plusMinutes(1))).isFalse();
        assertThat(partage.getDatePosition()).isEqualTo(MAINTENANT.plusMinutes(1));
        assertThat(partage.placer(12.48, -1.524, NiveauPosition.VILLE, MAINTENANT.plusMinutes(2))).isTrue();
    }

    @Test
    void unNiveauMoinsPrecisReArronditEtUnNiveauPlusPrecisEfface() {
        PartagePosition partage = new PartagePosition(1L, MAINTENANT);
        partage.placer(12.371234, -1.523456, NiveauPosition.QUARTIER, MAINTENANT);

        assertThat(partage.changerDeNiveau(NiveauPosition.QUARTIER, NiveauPosition.PAYS)).isTrue();
        assertThat(partage.getLatitude()).isEqualTo(12.0);
        assertThat(partage.getLongitude()).isEqualTo(-2.0);

        assertThat(partage.changerDeNiveau(NiveauPosition.PAYS, NiveauPosition.VILLE)).isTrue();
        assertThat(partage.getLatitude()).isNull();
        assertThat(partage.getLongitude()).isNull();
        assertThat(partage.getDatePosition()).isNull();

        assertThat(partage.changerDeNiveau(NiveauPosition.VILLE, NiveauPosition.CONTINENT)).isFalse();
    }

    @Test
    void laZoneDependDuNiveauEtNeMontreJamaisLaVilleAuNiveauPaysOuContinent() {
        assertThat(ZonesCarte.libelle(NiveauPosition.QUARTIER, "Ouagadougou", "Burkina Faso", 12.37, -1.52))
                .isEqualTo("Ouagadougou, Burkina Faso");
        assertThat(ZonesCarte.libelle(NiveauPosition.VILLE, " Ouagadougou ", "Burkina Faso", 12.4, -1.5))
                .isEqualTo("Ouagadougou, Burkina Faso");
        assertThat(ZonesCarte.libelle(NiveauPosition.VILLE, "Ouagadougou", null, null, null)).isEqualTo("Ouagadougou");
        assertThat(ZonesCarte.libelle(NiveauPosition.VILLE, null, "Burkina Faso", null, null)).isEqualTo("Burkina Faso");
        assertThat(ZonesCarte.libelle(NiveauPosition.PAYS, "Ouagadougou", "Burkina Faso", 12.0, -2.0))
                .isEqualTo("Burkina Faso");
        assertThat(ZonesCarte.libelle(NiveauPosition.CONTINENT, "Ouagadougou", "Burkina Faso", 10.0, 0.0))
                .isEqualTo("Afrique");
        assertThat(ZonesCarte.libelle(NiveauPosition.CONTINENT, "Ouagadougou", "Burkina Faso", null, null)).isNull();
        assertThat(ZonesCarte.libelle(NiveauPosition.PAYS, "Ouagadougou", " ", null, null)).isNull();
        assertThat(ZonesCarte.libelle(NiveauPosition.VILLE, null, null, 12.4, -1.5)).isNull();
    }

    @Test
    void continentsDesPointsArrondisADixDegres() {
        assertThat(ZonesCarte.continent(10, 0)).isEqualTo("Afrique"); // Ouagadougou
        assertThat(ZonesCarte.continent(10, -20)).isEqualTo("Afrique"); // Dakar
        assertThat(ZonesCarte.continent(-30, 30)).isEqualTo("Afrique"); // Johannesburg
        assertThat(ZonesCarte.continent(50, 0)).isEqualTo("Europe"); // Paris
        assertThat(ZonesCarte.continent(40, 120)).isEqualTo("Asie"); // Pékin
        assertThat(ZonesCarte.continent(20, 80)).isEqualTo("Asie"); // Inde
        assertThat(ZonesCarte.continent(40, -70)).isEqualTo("Amérique du Nord"); // New York
        assertThat(ZonesCarte.continent(-20, -50)).isEqualTo("Amérique du Sud"); // São Paulo
        assertThat(ZonesCarte.continent(-30, 150)).isEqualTo("Océanie"); // Sydney
        assertThat(ZonesCarte.continent(-80, 0)).isEqualTo("Antarctique");
    }

    @Test
    void lAgeDeLaPositionEstArrondiVersLeBas() {
        assertThat(ServicePositions.depuis(null, MAINTENANT)).isNull();
        assertThat(ServicePositions.depuis(MAINTENANT.minusSeconds(30), MAINTENANT))
                .isEqualTo(new DureeInactivite(0, UniteInactivite.MINUTES));
        assertThat(ServicePositions.depuis(MAINTENANT.minusMinutes(59), MAINTENANT))
                .isEqualTo(new DureeInactivite(59, UniteInactivite.MINUTES));
        assertThat(ServicePositions.depuis(MAINTENANT.minusHours(23).minusMinutes(59), MAINTENANT))
                .isEqualTo(new DureeInactivite(23, UniteInactivite.HEURES));
        assertThat(ServicePositions.depuis(MAINTENANT.minusHours(50), MAINTENANT))
                .isEqualTo(new DureeInactivite(2, UniteInactivite.JOURS));
    }
}
