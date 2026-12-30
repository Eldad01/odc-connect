package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Map;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Reprise des données de la migration V9, jouée sur un schéma à part : la base
 * est montée jusqu'à V8, des offres y sont créées comme avant, puis V9 est
 * appliquée.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class MigrationOffresV9Test {

    private static final String SCHEMA = "migration_v9";

    @Autowired
    private DataSource dataSource;
    @Autowired
    private JdbcTemplate jdbc;

    private Flyway flyway(String version) {
        return Flyway.configure()
                .dataSource(dataSource)
                .schemas(SCHEMA)
                .target(version)
                .load();
    }

    @AfterEach
    void supprimerLeSchema() {
        jdbc.execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
    }

    @Test
    void lAncienContactVaDansLEmailOuLeLienEtLesOffresExpireesRecoiventUneDateDeCloture() {
        flyway("8").migrate();
        jdbc.update("INSERT INTO " + SCHEMA + ".utilisateur (nom, prenom, email, role, statut) "
                + "VALUES ('Admin', 'ODC', 'admin-v9@exemple.com', 'ADMIN', 'ACTIF')");
        Long auteur = jdbc.queryForObject("SELECT id FROM " + SCHEMA + ".utilisateur", Long.class);
        LocalDateTime dateLimite = LocalDateTime.of(2026, 3, 1, 12, 0);
        inserer("Offre e-mail", " rh@exemple.com ", "ACTIVE", null, auteur);
        inserer("Offre lien", "https://exemple.com/postuler", "CLOTUREE", null, auteur);
        inserer("Offre expiree", "http://ancien.exemple.com", "EXPIREE", dateLimite, auteur);

        flyway("9").migrate();

        Map<String, Object> email = offre("Offre e-mail");
        assertThat(email.get("email_contact")).isEqualTo("rh@exemple.com");
        assertThat(email.get("lien_site")).isNull();
        assertThat(email.get("date_cloture")).isNull();
        assertThat(email.get("contact_candidature")).isEqualTo(" rh@exemple.com ");

        Map<String, Object> lien = offre("Offre lien");
        assertThat(lien.get("lien_site")).isEqualTo("https://exemple.com/postuler");
        assertThat(lien.get("email_contact")).isNull();
        assertThat(lien.get("date_cloture")).isNull();

        Map<String, Object> expiree = offre("Offre expiree");
        assertThat(expiree.get("lien_site")).isEqualTo("http://ancien.exemple.com");
        assertThat(((Timestamp) expiree.get("date_cloture")).toLocalDateTime()).isEqualTo(dateLimite);

        // contact_candidature n'est plus obligatoire
        jdbc.update("INSERT INTO " + SCHEMA + ".offre (titre, organisation, type_contrat, description, "
                + "competences_requises, auteur_id, email_contact) "
                + "VALUES ('Nouvelle', 'Orange', 'STAGE', 'D', 'C', ?, 'rh@exemple.com')", auteur);
    }

    private void inserer(String titre, String contact, String statut, LocalDateTime dateLimite, Long auteur) {
        jdbc.update("INSERT INTO " + SCHEMA + ".offre (titre, organisation, type_contrat, description, "
                + "competences_requises, contact_candidature, statut, date_limite, auteur_id) "
                + "VALUES (?, 'Orange', 'STAGE', 'Description', 'Java', ?, ?, ?, ?)",
                titre, contact, statut, dateLimite, auteur);
    }

    private Map<String, Object> offre(String titre) {
        return jdbc.queryForMap("SELECT * FROM " + SCHEMA + ".offre WHERE titre = ?", titre);
    }
}
