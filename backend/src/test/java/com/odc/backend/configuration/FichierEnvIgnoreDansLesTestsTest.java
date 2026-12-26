package com.odc.backend.configuration;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

/**
 * Le fichier .env est bien lu par le mécanisme normal de Spring Boot (même
 * import que application.properties), puis retiré pendant les tests.
 * Un vrai fichier .env temporaire est utilisé : le .env du développeur n'est
 * jamais lu.
 */
class FichierEnvIgnoreDansLesTestsTest {

    @TempDir
    Path dossier;

    @Test
    void leFichierEnvEstLuNormalementPuisRetireDansLesTests() throws Exception {
        Files.writeString(dossier.resolve(".env"), """
                ADMIN_EMAIL=admin.du.poste@exemple.com
                ADMIN_MOT_DE_PASSE=MotDePasseDuPoste1
                MAIL_USERNAME=compte.gmail@exemple.com
                MAIL_PASSWORD=secret-du-poste
                """);
        Path vide = Files.createDirectory(dossier.resolve("vide"));
        StandardEnvironment environnement = new StandardEnvironment();
        String adresseDossier = dossier.toAbsolutePath().toString().replace('\\', '/');
        environnement.getPropertySources().addFirst(new MapPropertySource("test", Map.of(
                // Uniquement ce dossier vide : ni application.properties ni le vrai .env ne sont lus.
                "spring.config.location", "optional:file:" + vide.toAbsolutePath().toString().replace('\\', '/') + "/",
                // Même forme d'import que application.properties.
                "spring.config.import", "optional:file:" + adresseDossier + "/.env[.properties]",
                "app.admin.email", "${ADMIN_EMAIL:}",
                "spring.mail.username", "${MAIL_USERNAME:}")));

        // Démarrage normal : Spring Boot charge le .env.
        ConfigDataEnvironmentPostProcessor.applyTo(environnement);
        assertThat(environnement.getProperty("app.admin.email")).isEqualTo("admin.du.poste@exemple.com");
        assertThat(environnement.getProperty("spring.mail.username")).isEqualTo("compte.gmail@exemple.com");

        // Pendant les tests : le .env est retiré, ses valeurs disparaissent.
        new FichierEnvIgnoreDansLesTests().postProcessEnvironment(environnement, null);
        assertThat(environnement.getProperty("app.admin.email")).isEmpty();
        assertThat(environnement.getProperty("app.admin.mot-de-passe", "")).isEmpty();
        assertThat(environnement.getProperty("spring.mail.username")).isEmpty();
        assertThat(environnement.getProperty("MAIL_PASSWORD")).isNull();
        assertThat(environnement.getPropertySources().contains("test")).isTrue();
    }

    @Test
    void reconnaitSeulementUnFichierNommeExactementEnv() {
        assertThat(FichierEnvIgnoreDansLesTests.vientDuFichierEnv(
                "Config resource 'file [..\\.env]' via location 'optional:file:../.env[.properties]'")).isTrue();
        assertThat(FichierEnvIgnoreDansLesTests.vientDuFichierEnv(
                "Config resource 'file [.env]' via location 'optional:file:.env[.properties]'")).isTrue();
        assertThat(FichierEnvIgnoreDansLesTests.vientDuFichierEnv(
                "Config resource 'file [/srv/odc/.env]' via location 'optional:file:/srv/odc/.env'")).isTrue();
        assertThat(FichierEnvIgnoreDansLesTests.vientDuFichierEnv(
                "Config resource 'class path resource [application.properties]'")).isFalse();
        assertThat(FichierEnvIgnoreDansLesTests.vientDuFichierEnv(
                "Config resource 'file [.env.example]' via location 'optional:file:.env.example'")).isFalse();
        assertThat(FichierEnvIgnoreDansLesTests.vientDuFichierEnv(null)).isFalse();
    }
}
