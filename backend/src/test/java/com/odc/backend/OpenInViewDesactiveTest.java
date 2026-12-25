package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.orm.jpa.support.OpenEntityManagerInViewInterceptor;
import org.springframework.transaction.annotation.Transactional;

/**
 * spring.jpa.open-in-view est désactivé : sinon une connexion à la base serait
 * gardée pendant toute la requête, y compris pendant le calcul BCrypt de la
 * connexion, et le réservoir de connexions se viderait sous la charge.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class OpenInViewDesactiveTest {

    @Autowired
    private ApplicationContext contexte;
    @Autowired
    private Environment environnement;

    @Test
    void openInViewEstDesactive() {
        assertThat(environnement.getProperty("spring.jpa.open-in-view")).isEqualTo("false");
        // Aucun intercepteur ne garde l'EntityManager (et sa connexion) ouvert pendant la requête
        assertThat(contexte.getBeansOfType(OpenEntityManagerInViewInterceptor.class)).isEmpty();
    }
}
