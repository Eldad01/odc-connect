package com.odc.backend.planificateur;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.odc.backend.service.CompteurConsultations;

/** Écriture planifiée du compteur : active par défaut (production), désactivable pour les tests. */
class TacheConsultationsTest {

    private final ApplicationContextRunner contexte = new ApplicationContextRunner()
            .withBean(CompteurConsultations.class, () -> mock(CompteurConsultations.class))
            .withUserConfiguration(TacheConsultations.class);

    @Test
    void laTacheEstActiveSansPropriete() {
        contexte.run(application -> assertThat(application).hasSingleBean(TacheConsultations.class));
    }

    @Test
    void laTacheEstAbsenteQuandLaProprieteVautFalse() {
        contexte.withPropertyValues("app.consultations.ecriture-planifiee=false")
                .run(application -> assertThat(application).doesNotHaveBean(TacheConsultations.class));
    }

    @Test
    void laTacheEcritLeLotDuCompteur() {
        CompteurConsultations compteur = mock(CompteurConsultations.class);

        new TacheConsultations(compteur).ecrireConsultations();

        verify(compteur).ecrire();
    }
}
