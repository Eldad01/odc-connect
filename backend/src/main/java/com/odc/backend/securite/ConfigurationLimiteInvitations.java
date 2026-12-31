package com.odc.backend.securite;

import java.time.Clock;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Déclare la limite par adresse IP des routes publiques des invitations. Elle est
 * déclarée ici plutôt qu'avec @Component, pour que les tests de contrôleur
 * (@WebMvcTest) qui ne la concernent pas ne la chargent pas.
 */
@Configuration
public class ConfigurationLimiteInvitations {

    @Bean
    public AdresseClient adresseClient(
            @Value("${app.securite.proxys-de-confiance:172.16.0.0/12}") String proxysDeConfiance) {
        return new AdresseClient(proxysDeConfiance);
    }

    @Bean
    public LimiteRequetesInvitations limiteRequetesInvitations(AdresseClient adresseClient,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolveur, Clock horloge,
            @Value("${app.invitations.requetes-par-minute:20}") int requetesParMinute) {
        return new LimiteRequetesInvitations(adresseClient, resolveur, horloge, requetesParMinute);
    }
}
