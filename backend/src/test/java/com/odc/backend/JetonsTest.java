package com.odc.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.TypeJeton;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.LienExpireException;
import com.odc.backend.service.ServiceJeton;

/** ServiceJeton réel (tâche 2) avec PostgreSQL : contenu de la table jeton et requêtes. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class JetonsTest {

    @Autowired
    private ServiceJeton serviceJeton;
    @Autowired
    private UtilisateurDepot utilisateurDepot;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void laBaseNeContientQueLEmpreinteDuJeton() {
        Utilisateur awa = participant();

        String valeur = serviceJeton.creerJeton(awa, TypeJeton.ACTIVATION);

        String enBase = jdbc.queryForObject(
                "select valeur_hachee from jeton where utilisateur_id = ?", String.class, awa.getId());
        assertThat(enBase).hasSize(64).isNotEqualTo(valeur);
    }

    @Test
    void unJetonNeSertQuUneFois() {
        Utilisateur awa = participant();
        String valeur = serviceJeton.creerJeton(awa, TypeJeton.ACTIVATION);

        assertThat(serviceJeton.consommerJeton(valeur, TypeJeton.ACTIVATION).getId()).isEqualTo(awa.getId());
        assertThatThrownBy(() -> serviceJeton.consommerJeton(valeur, TypeJeton.ACTIVATION))
                .isInstanceOf(LienExpireException.class);
    }

    @Test
    void invaliderRendInutilisablesLesJetonsDuTypeSeulement() {
        Utilisateur awa = participant();
        String renouvellement = serviceJeton.creerJeton(awa, TypeJeton.RAFRAICHISSEMENT);
        String activation = serviceJeton.creerJeton(awa, TypeJeton.ACTIVATION);

        serviceJeton.invaliderJetons(awa, TypeJeton.RAFRAICHISSEMENT);

        assertThatThrownBy(() -> serviceJeton.consommerJeton(renouvellement, TypeJeton.RAFRAICHISSEMENT))
                .isInstanceOf(LienExpireException.class);
        assertThat(serviceJeton.consommerJeton(activation, TypeJeton.ACTIVATION).getId()).isEqualTo(awa.getId());
    }

    private Utilisateur participant() {
        return utilisateurDepot.saveAndFlush(
                new Utilisateur("Kaboré", "Awa", "awa@exemple.com", Role.PARTICIPANT, StatutCompte.INVITATION_ENVOYEE));
    }
}
