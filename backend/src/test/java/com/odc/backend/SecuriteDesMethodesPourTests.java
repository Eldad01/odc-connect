package com.odc.backend;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;

/**
 * Active @PreAuthorize dans les tests @WebMvcTest : ces tests ne chargent que
 * le contrôleur, pas securite/ConfigurationSecurite (qui porte
 * @EnableMethodSecurity dans l'application).
 */
@TestConfiguration
@EnableMethodSecurity
public class SecuriteDesMethodesPourTests {
}
