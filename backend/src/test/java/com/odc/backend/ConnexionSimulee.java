package com.odc.backend;

import java.util.List;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.test.context.TestSecurityContextHolder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.odc.backend.entite.Role;

/**
 * Simule, dans les tests MockMvc, l'utilisateur connecté tel que le crée le
 * vrai filtre JWT : l'e-mail est le nom (claim « sub »), le rôle devient
 * l'autorité ROLE_ADMIN ou ROLE_PARTICIPANT.
 * <p>
 * Le contexte de sécurité est rempli (pour @PreAuthorize) et la requête porte
 * le même utilisateur (pour le paramètre Principal des contrôleurs), même
 * quand les filtres de sécurité sont désactivés. Spring Security vide ce
 * contexte de test après chaque test.
 */
public final class ConnexionSimulee {

    private ConnexionSimulee() {
    }

    /** Un administrateur connecté avec cette adresse e-mail. */
    public static RequestPostProcessor admin(String email) {
        return connecte(email, Role.ADMIN);
    }

    /** Un participant connecté avec cette adresse e-mail. */
    public static RequestPostProcessor participant(String email) {
        return connecte(email, Role.PARTICIPANT);
    }

    /** Un utilisateur connecté avec cette adresse e-mail et ce rôle. */
    public static RequestPostProcessor connecte(String email, Role role) {
        Jwt jeton = Jwt.withTokenValue("jeton-de-test")
                .header("alg", "HS256")
                .subject(email)
                .claim("role", role.name())
                .build();
        JwtAuthenticationToken authentification = new JwtAuthenticationToken(jeton,
                List.of(new SimpleGrantedAuthority("ROLE_" + role.name())), email);
        return requete -> {
            TestSecurityContextHolder.setAuthentication(authentification);
            requete.setUserPrincipal(authentification);
            return requete;
        };
    }
}
