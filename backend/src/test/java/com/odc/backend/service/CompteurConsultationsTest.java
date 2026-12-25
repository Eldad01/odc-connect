package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.PlatformTransactionManager;

import com.odc.backend.depot.OffreDepot;

/** Consultations comptées en mémoire puis écrites par lot, une requête par offre. */
class CompteurConsultationsTest {

    private final OffreDepot offreDepot = mock(OffreDepot.class);
    private final CompteurConsultations compteur = new CompteurConsultations(offreDepot,
            mock(PlatformTransactionManager.class));

    @Test
    void lesConsultationsSontEcritesParLotUneRequeteParOffre() {
        compteur.ajouter(1L);
        compteur.ajouter(1L);
        compteur.ajouter(1L);
        compteur.ajouter(2L);
        verify(offreDepot, never()).ajouterConsultations(anyLong(), anyLong());

        assertThat(compteur.ecrire()).isEqualTo(2);

        verify(offreDepot).ajouterConsultations(1L, 3L);
        verify(offreDepot).ajouterConsultations(2L, 1L);
        verify(offreDepot, times(2)).ajouterConsultations(anyLong(), anyLong());
    }

    @Test
    void unLotDejaEcritNEstPasEcritDeuxFois() {
        compteur.ajouter(1L);
        compteur.ecrire();

        assertThat(compteur.ecrire()).isZero();
        assertThat(compteur.enAttente(1L)).isZero();
        verify(offreDepot, times(1)).ajouterConsultations(anyLong(), anyLong());
    }

    @Test
    void enCasDErreurLesConsultationsSontGardeesPourLeLotSuivant() {
        compteur.ajouter(1L);
        compteur.ajouter(1L);
        when(offreDepot.ajouterConsultations(any(), any()))
                .thenThrow(new DataAccessResourceFailureException("base indisponible"))
                .thenReturn(1);

        assertThat(compteur.ecrire()).isZero();
        assertThat(compteur.enAttente(1L)).isEqualTo(2);

        compteur.ajouter(1L);
        assertThat(compteur.ecrire()).isEqualTo(1);
        verify(offreDepot).ajouterConsultations(1L, 3L);
    }

    @Test
    void rienNEstPerduALArretDeLApplication() {
        compteur.ajouter(5L);

        compteur.ecrireAvantArret();

        verify(offreDepot).ajouterConsultations(5L, 1L);
    }
}
