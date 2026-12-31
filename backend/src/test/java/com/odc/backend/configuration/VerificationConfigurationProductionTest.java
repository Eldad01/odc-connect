package com.odc.backend.configuration;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** Démarrage en production : refusé sans Gmail ou avec les liens affichés, normal sinon. */
class VerificationConfigurationProductionTest {

    private final ApplicationContextRunner demarrage = new ApplicationContextRunner()
            .withUserConfiguration(VerificationConfigurationProduction.class);

    @Test
    void enProductionSansGmailLeDemarrageEstRefuse() {
        demarrage.withPropertyValues("app.production=true", "spring.mail.username=", "spring.mail.password=")
                .run(contexte -> {
                    assertThat(contexte).hasFailed();
                    assertThat(contexte.getStartupFailure()).rootCause()
                            .hasMessage(VerificationConfigurationProduction.GMAIL_ABSENT);
                });
        demarrage.withPropertyValues("app.production=true", "spring.mail.username=odc@gmail.com",
                "spring.mail.password=").run(contexte -> assertThat(contexte).hasFailed());
    }

    @Test
    void enProductionAvecLesLiensAffichesLeDemarrageEstRefuse() {
        demarrage.withPropertyValues("app.production=true", "spring.mail.username=odc@gmail.com",
                "spring.mail.password=secret", "app.email.afficher-liens=true")
                .run(contexte -> {
                    assertThat(contexte).hasFailed();
                    assertThat(contexte.getStartupFailure()).rootCause()
                            .hasMessage(VerificationConfigurationProduction.LIENS_AFFICHES);
                });
    }

    @Test
    void demarrageNormalEnProductionBienConfigureeEtEnDeveloppement() {
        demarrage.withPropertyValues("app.production=true", "spring.mail.username=odc@gmail.com",
                "spring.mail.password=secret").run(contexte -> assertThat(contexte).hasNotFailed());
        demarrage.withPropertyValues("app.email.afficher-liens=true")
                .run(contexte -> assertThat(contexte).hasNotFailed());
    }
}
