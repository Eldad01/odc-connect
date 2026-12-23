package com.odc.backend.securite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.util.ReflectionTestUtils;

import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.Utilisateur;

/** Contenu et signature du jeton d'accès JWT (tâche 1), sans base de données. */
class ServiceJetonAccesTest {

    private static final String SECRET = "cle-de-test-uniquement-pour-les-tests-0123456789";

    private final ConfigurationSecurite configuration = new ConfigurationSecurite(SECRET);
    private final JwtDecoder decodeur = configuration.decodeurJwt();

    @Test
    void leJetonContientLEmailLIdentifiantEtLeRoleEtDure15Minutes() {
        ServiceJetonAcces service = new ServiceJetonAcces(configuration.encodeurJwt(), Clock.systemUTC());

        Jwt jwt = decodeur.decode(service.creer(utilisateur(7L, "awa@exemple.com", Role.PARTICIPANT)));

        assertThat(jwt.getSubject()).isEqualTo("awa@exemple.com");
        assertThat(((Number) jwt.getClaim("id")).longValue()).isEqualTo(7L);
        assertThat(jwt.getClaimAsString("role")).isEqualTo("PARTICIPANT");
        assertThat(jwt.getHeaders()).containsEntry("alg", "HS256");
        assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())).isEqualTo(Duration.ofMinutes(15));
    }

    @Test
    void leRoleDevientUneAutoriteRoleEtLeNomEstLEmail() {
        ServiceJetonAcces service = new ServiceJetonAcces(configuration.encodeurJwt(), Clock.systemUTC());
        Jwt jwt = decodeur.decode(service.creer(utilisateur(1L, "admin@odc.bf", Role.ADMIN)));

        JwtAuthenticationToken connexion = (JwtAuthenticationToken) ConfigurationSecurite.convertisseurJeton()
                .convert(jwt);

        assertThat(connexion.getName()).isEqualTo("admin@odc.bf");
        List<String> autorites = connexion.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList();
        // Spring Security 7 ajoute aussi l'autorité FACTOR_BEARER (connexion par jeton)
        assertThat(autorites).contains("ROLE_ADMIN").doesNotContain("ROLE_PARTICIPANT");
    }

    @Test
    void unJetonExpireEstRefuse() {
        Clock ilYA16Minutes = Clock.fixed(Instant.now().minus(Duration.ofMinutes(16)), ZoneOffset.UTC);
        ServiceJetonAcces service = new ServiceJetonAcces(configuration.encodeurJwt(), ilYA16Minutes);
        String jeton = service.creer(utilisateur(7L, "awa@exemple.com", Role.PARTICIPANT));

        assertThatThrownBy(() -> decodeur.decode(jeton)).isInstanceOf(JwtException.class);
    }

    @Test
    void unJetonSigneAvecUneAutreCleEstRefuse() {
        ConfigurationSecurite autreCle = new ConfigurationSecurite("une-autre-cle-de-test-0123456789-abcdef");
        String jeton = new ServiceJetonAcces(autreCle.encodeurJwt(), Clock.systemUTC())
                .creer(utilisateur(7L, "awa@exemple.com", Role.PARTICIPANT));

        assertThatThrownBy(() -> decodeur.decode(jeton)).isInstanceOf(JwtException.class);
    }

    @Test
    void unSecretTropCourtEmpecheLeDemarrage() {
        assertThatThrownBy(() -> new ConfigurationSecurite("trop-court"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 caractères");
    }

    private static Utilisateur utilisateur(Long id, String email, Role role) {
        Utilisateur utilisateur = new Utilisateur("Kaboré", "Awa", email, role, StatutCompte.ACTIF);
        ReflectionTestUtils.setField(utilisateur, "id", id);
        return utilisateur;
    }
}
