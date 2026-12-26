package com.odc.backend.configuration;

import java.util.List;
import java.util.regex.Pattern;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.PropertySource;

/**
 * TESTS SEULEMENT (déclaré dans src/test/resources/META-INF/spring.factories) :
 * retire de la configuration le fichier .env du développeur, chargé par
 * spring.config.import dans application.properties.
 * <p>
 * Sans cela, les tests dépendaient du poste : le premier administrateur du
 * .env était créé dans chaque base de test, et de vrais e-mails pouvaient
 * partir si des identifiants Gmail y figuraient. Les tests voient maintenant
 * la même configuration que la CI (aucun .env). Le démarrage normal de l'API
 * n'est pas concerné : cette classe n'existe pas dans le jar.
 */
public class FichierEnvIgnoreDansLesTests implements EnvironmentPostProcessor, Ordered {

    /** Nom de la source créée par l'import, par exemple « Config resource 'file [..\.env]' via location ... ». */
    private static final Pattern FICHIER_ENV = Pattern.compile("file \\[(?:[^\\]]*[\\\\/])?\\.env\\]");

    /** Juste après le chargement de la configuration (application.properties et ses imports). */
    @Override
    public int getOrder() {
        return ConfigDataEnvironmentPostProcessor.ORDER + 1;
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environnement, SpringApplication application) {
        List<String> aRetirer = environnement.getPropertySources().stream()
                .map(PropertySource::getName)
                .filter(FichierEnvIgnoreDansLesTests::vientDuFichierEnv)
                .toList();
        aRetirer.forEach(environnement.getPropertySources()::remove);
    }

    /** Vrai si cette source de configuration est un fichier nommé exactement .env. */
    static boolean vientDuFichierEnv(String nomSource) {
        return nomSource != null && FICHIER_ENV.matcher(nomSource).find();
    }
}
