package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;

/**
 * Recherche du compte par e-mail (appelée à chaque requête) : insensible aux
 * majuscules, et servie par l'index idx_utilisateur_email_minuscules (V6).
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class RechercheParEmailTest {

    @Autowired
    private UtilisateurDepot utilisateurDepot;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void retrouveLeCompteQuellesQueSoientLesMajuscules() {
        Utilisateur awa = utilisateurDepot.saveAndFlush(
                new Utilisateur("Ouédraogo", "Awa", "awa.ouedraogo@exemple.com", Role.PARTICIPANT, StatutCompte.ACTIF));

        assertThat(utilisateurDepot.findByEmailIgnoreCase("Awa.Ouedraogo@EXEMPLE.com"))
                .get().extracting(Utilisateur::getId).isEqualTo(awa.getId());
        assertThat(utilisateurDepot.existsByEmailIgnoreCase("AWA.OUEDRAOGO@exemple.com")).isTrue();
        assertThat(utilisateurDepot.findByEmailIgnoreCase("inconnu@exemple.com")).isEmpty();
        assertThat(utilisateurDepot.existsByEmailIgnoreCase("inconnu@exemple.com")).isFalse();
    }

    @Test
    void laRechercheParEmailEnMinusculesPeutUtiliserLIndexV6() {
        // Sur une petite base de test, PostgreSQL préfère parcourir la table : on le lui interdit
        // pour vérifier que la condition lower(email) = lower(?) correspond bien à l'index.
        jdbc.execute("SET LOCAL enable_seqscan = off");
        List<String> plan = jdbc.queryForList(
                "EXPLAIN SELECT id FROM utilisateur WHERE lower(email) = lower('awa@exemple.com')", String.class);

        assertThat(String.join("\n", plan)).contains("idx_utilisateur_email_minuscules");
    }
}
