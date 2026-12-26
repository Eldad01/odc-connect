package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URL;
import java.util.Collections;
import java.util.Properties;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.UrlResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

import com.odc.backend.configuration.FichierEnvIgnoreDansLesTests;

/**
 * Dans un vrai contexte de test, aucune valeur ne vient du .env du
 * développeur : pas de premier administrateur ni d'identifiants e-mail. Les
 * valeurs ne sont jamais affichées, même en cas d'échec.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class FichierEnvIgnoreTest {

    @Autowired
    private ConfigurableEnvironment environnement;

    @Test
    void lesTestsNeChargentPasLeFichierEnv() {
        boolean fichierEnvCharge = environnement.getPropertySources().stream()
                .map(PropertySource::getName)
                .anyMatch(nom -> nom.contains("file [") && nom.contains(".env]"));
        assertThat(fichierEnvCharge).as("une source de configuration vient d'un fichier .env").isFalse();
    }

    @Test
    void niPremierAdministrateurNiIdentifiantsEMailVenantDuPoste() {
        for (String cle : new String[] { "app.admin.email", "app.admin.prenom", "app.admin.nom",
                "app.admin.mot-de-passe", "spring.mail.username", "spring.mail.password" }) {
            boolean vide = environnement.getProperty(cle, "").isEmpty();
            assertThat(vide).as(cle + " doit être vide pendant les tests").isTrue();
        }
    }

    @Test
    void leFiltreEstInscritAupresDeSpringBoot() throws Exception {
        boolean inscrit = false;
        for (URL fichier : Collections.list(getClass().getClassLoader().getResources("META-INF/spring.factories"))) {
            Properties proprietes = PropertiesLoaderUtils.loadProperties(new UrlResource(fichier));
            String processeurs = proprietes.getProperty(EnvironmentPostProcessor.class.getName(), "");
            inscrit |= processeurs.contains(FichierEnvIgnoreDansLesTests.class.getName());
        }
        assertThat(inscrit).isTrue();
    }
}
