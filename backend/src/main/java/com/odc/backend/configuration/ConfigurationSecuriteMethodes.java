package com.odc.backend.configuration;

import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;

/** Active @PreAuthorize sur les endpoints : lecture connecté, écriture ADMIN. */
@Configuration
@EnableMethodSecurity
public class ConfigurationSecuriteMethodes {
}
