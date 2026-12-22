package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.sql.PreparedStatement;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementSetter;

import com.odc.backend.entite.StatutParcours;
import com.odc.backend.service.EcritureLotsParticipants.NouveauCompte;
import com.odc.backend.service.EcritureLotsParticipants.NouveauParcours;

/** Construction des requêtes SQL groupées de l'importation (US 01, tâche 3). */
@ExtendWith(MockitoExtension.class)
class EcritureLotsParticipantsTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Test
    void neRequetePasLaBasePourUneListeVide() {
        EcritureLotsParticipants ecriture = new EcritureLotsParticipants(jdbcTemplate);

        ecriture.insererUtilisateurs(List.of());
        ecriture.insererParcoursEtPeriodes(List.of());

        verifyNoInteractions(jdbcTemplate);
    }

    @Test
    void insereTousLesComptesEnUneRequeteGroupee() throws Exception {
        EcritureLotsParticipants ecriture = new EcritureLotsParticipants(jdbcTemplate);

        ecriture.insererUtilisateurs(List.of(
                new NouveauCompte("Kaboré", "Awa", "awa@exemple.com"),
                new NouveauCompte("Traoré", "Moussa", "moussa@exemple.com")));

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<PreparedStatementSetter> setter = ArgumentCaptor.forClass(PreparedStatementSetter.class);
        verify(jdbcTemplate).update(sql.capture(), setter.capture());
        assertThat(sql.getValue()).isEqualTo(
                "INSERT INTO utilisateur (nom, prenom, email, role, statut) VALUES "
                        + "(?, ?, ?, 'PARTICIPANT', 'INVITATION_ENVOYEE'), "
                        + "(?, ?, ?, 'PARTICIPANT', 'INVITATION_ENVOYEE')");

        PreparedStatement requete = mock(PreparedStatement.class);
        setter.getValue().setValues(requete);
        verify(requete).setString(1, "Kaboré");
        verify(requete).setString(2, "Awa");
        verify(requete).setString(3, "awa@exemple.com");
        verify(requete).setString(4, "Traoré");
        verify(requete).setString(5, "Moussa");
        verify(requete).setString(6, "moussa@exemple.com");
    }

    @Test
    void insereLesParcoursEtLeurPremierePeriodeValideeEnUneRequete() throws Exception {
        EcritureLotsParticipants ecriture = new EcritureLotsParticipants(jdbcTemplate);

        ecriture.insererParcoursEtPeriodes(List.of(
                new NouveauParcours(1L, 10L, StatutParcours.EN_COURS),
                new NouveauParcours(2L, 11L, StatutParcours.TERMINEE)));

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<PreparedStatementSetter> setter = ArgumentCaptor.forClass(PreparedStatementSetter.class);
        verify(jdbcTemplate).update(sql.capture(), setter.capture());
        assertThat(sql.getValue())
                .startsWith("WITH demandes(participant_id, formation_id, statut) AS (VALUES ")
                .contains("(CAST(? AS BIGINT), CAST(? AS BIGINT), CAST(? AS VARCHAR)), "
                        + "(CAST(? AS BIGINT), CAST(? AS BIGINT), CAST(? AS VARCHAR))")
                .contains("INSERT INTO parcours (participant_id, formation_id)")
                .contains("INSERT INTO periode_parcours (parcours_id, statut, verification)")
                .contains("'VALIDE'")
                .doesNotContain(", )");

        PreparedStatement requete = mock(PreparedStatement.class);
        setter.getValue().setValues(requete);
        verify(requete).setLong(1, 1L);
        verify(requete).setLong(2, 10L);
        verify(requete).setString(3, "EN_COURS");
        verify(requete).setLong(4, 2L);
        verify(requete).setLong(5, 11L);
        verify(requete).setString(6, "TERMINEE");
    }
}
