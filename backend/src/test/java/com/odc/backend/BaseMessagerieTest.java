package com.odc.backend;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import java.time.LocalDate;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.ConversationDepot;
import com.odc.backend.depot.FormationDepot;
import com.odc.backend.depot.ParcoursDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.Formation;
import com.odc.backend.entite.Parcours;
import com.odc.backend.entite.PeriodeParcours;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.StatutParcours;
import com.odc.backend.entite.Utilisateur;

import jakarta.persistence.EntityManager;

/**
 * Base des tests d'intégration de la messagerie : PostgreSQL (Testcontainers),
 * vraie chaîne de filtres de sécurité, jeton simulé avec jwt() (e-mail dans
 * "sub", rôle en autorité). Chaque test est annulé à la fin.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
abstract class BaseMessagerieTest {

    @Autowired
    protected MockMvc mockMvc;
    @Autowired
    protected UtilisateurDepot utilisateurDepot;
    @Autowired
    protected FormationDepot formationDepot;
    @Autowired
    protected ConversationDepot conversationDepot;
    @Autowired
    protected ParcoursDepot parcoursDepot;
    @Autowired
    protected JdbcTemplate jdbc;
    @Autowired
    protected EntityManager entityManager;

    /** Simule la connexion de cet utilisateur, comme le filtre JWT. */
    protected static RequestPostProcessor connecte(Utilisateur utilisateur) {
        return jwt().jwt(jeton -> jeton.subject(utilisateur.getEmail())
                .claim("id", utilisateur.getId())
                .claim("role", utilisateur.getRole().name()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + utilisateur.getRole().name()));
    }

    /** Jeton valide avec un autre rôle que celui du compte (pour les tests « mauvais rôle »). */
    protected static RequestPostProcessor connecteAvecLeRole(Utilisateur utilisateur, Role role) {
        return jwt().jwt(jeton -> jeton.subject(utilisateur.getEmail()).claim("role", role.name()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }

    protected Utilisateur participant(String prenom) {
        return utilisateur(prenom, "Participant", Role.PARTICIPANT, StatutCompte.ACTIF);
    }

    protected Utilisateur admin(String prenom) {
        return utilisateur(prenom, "Admin", Role.ADMIN, StatutCompte.ACTIF);
    }

    protected Utilisateur utilisateur(String prenom, String nom, Role role, StatutCompte statut) {
        return utilisateurDepot.save(new Utilisateur(nom, prenom, prenom.toLowerCase() + "@exemple.com", role, statut));
    }

    /**
     * Crée une formation et son groupe de messagerie, comme le fait l'application
     * (ServiceFormation à la création, ou au démarrage pour les formations existantes).
     */
    protected Formation formation(String intitule) {
        Formation formation = formationDepot.saveAndFlush(new Formation(intitule));
        conversationDepot.creerGroupe(formation.getId());
        return formation;
    }

    /** Déclare une période dans cette formation, validée par l'administrateur. */
    protected void formationValidee(Utilisateur participant, Formation formation) {
        periode(participant, formation, true);
    }

    /** Déclare une période dans cette formation, encore en attente de vérification. */
    protected void formationEnAttente(Utilisateur participant, Formation formation) {
        periode(participant, formation, false);
    }

    private void periode(Utilisateur participant, Formation formation, boolean validee) {
        Parcours parcours = parcoursDepot.findByParticipantIdAndFormationId(participant.getId(), formation.getId())
                .orElseGet(() -> new Parcours(participant, formation));
        PeriodeParcours periode = parcours.ajouterPeriode(StatutParcours.TERMINEE, LocalDate.of(2024, 1, 1),
                LocalDate.of(2024, 6, 30), true);
        if (validee) {
            periode.valider();
        }
        parcoursDepot.save(parcours);
    }

    /** Écrit en base ce qui est en attente puis vide le cache JPA, pour relire l'état réel. */
    protected void synchroniser() {
        entityManager.flush();
        entityManager.clear();
    }
}
