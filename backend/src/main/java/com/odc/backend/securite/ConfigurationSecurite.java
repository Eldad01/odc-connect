package com.odc.backend.securite;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

import com.odc.backend.service.ServiceActivite;

import jakarta.servlet.DispatcherType;

/**
 * Configuration de Spring Security (CDC, section 4.2).
 * <ul>
 * <li>Aucune session : chaque requête porte son jeton d'accès JWT dans l'en-tête
 * {@code Authorization: Bearer ...}.</li>
 * <li>Le jeton est signé en HMAC-SHA256 avec la clé {@code app.jwt.secret}
 * (variable d'environnement JWT_SECRET, 32 caractères au moins).</li>
 * <li>Les droits de chaque adresse suivent le tableau de la section 3.5.</li>
 * <li>{@code @EnableMethodSecurity} permet {@code @PreAuthorize} dans les contrôleurs.</li>
 * </ul>
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class ConfigurationSecurite {

    /** Coût de BCrypt (section 4.2) : volontairement lent contre les attaques. */
    static final int COUT_BCRYPT = 12;

    /** Nom du claim qui porte le rôle (ADMIN ou PARTICIPANT) dans le jeton d'accès. */
    static final String CLAIM_ROLE = "role";

    /** Adresses accessibles sans être connecté. */
    private static final RequestMatcher ADRESSES_PUBLIQUES = new OrRequestMatcher(
            adresse("/auth/connexion"),
            adresse("/auth/activation"),
            adresse("/auth/renouvellement"),
            adresse("/auth/mot-de-passe-oublie"),
            adresse("/auth/nouveau-mot-de-passe"),
            adresse(HttpMethod.POST, "/invitations/verification"),
            adresse(HttpMethod.POST, "/invitations/inscription"),
            adresse("/actuator/health"),
            adresse("/actuator/health/**"),
            adresse("/swagger-ui.html"),
            adresse("/swagger-ui/**"),
            adresse("/v3/api-docs"),
            adresse("/v3/api-docs/**"),
            adresse("/error"));

    private final SecretKey cle;

    public ConfigurationSecurite(@Value("${app.jwt.secret}") String secret) {
        this.cle = cle(secret);
    }

    @Bean
    public SecurityFilterChain chaineDeSecurite(HttpSecurity http, GestionnaireErreursSecurite erreurs,
            ServiceActivite serviceActivite) throws Exception {
        http
                // Le front Angular appelle l'API : on reprend les règles de ConfigurationCors.
                .cors(Customizer.withDefaults())
                // API sans session ni formulaire : la protection CSRF ne sert pas.
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(acces -> acces
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(ADRESSES_PUBLIQUES).permitAll()
                        .requestMatchers(adresse("/auth/deconnexion")).authenticated()
                        // Formations et offres : lecture pour tout utilisateur connecté, le reste pour l'ADMIN
                        .requestMatchers(adresse(HttpMethod.GET, "/formations/**")).authenticated()
                        .requestMatchers(adresse(HttpMethod.GET, "/offres/**")).authenticated()
                        .requestMatchers(adresse("/formations/**"), adresse("/offres/**")).hasRole("ADMIN")
                        // Attestation : ADMIN ou propriétaire, vérifié par ServiceAttestations
                        .requestMatchers(adresse(HttpMethod.GET, "/periodes/*/attestation")).authenticated()
                        .requestMatchers(adresse("/participants/**"), adresse("/statistiques/**"),
                                adresse("/periodes/**")).hasRole("ADMIN")
                        // Tableau de bord et demandes d'adhésion : ADMIN
                        .requestMatchers(adresse("/admin/**"), adresse("/demandes-adhesion"),
                                adresse("/demandes-adhesion/**")).hasRole("ADMIN")
                        // Mon profil : tout utilisateur connecté (les administrateurs aussi)
                        .requestMatchers(adresse("/moi/profil"), adresse("/moi/publications-enregistrees"))
                                .authenticated()
                        .requestMatchers(adresse("/moi/**")).hasRole("PARTICIPANT")
                        // Messagerie, annuaire, positions et notifications : tout utilisateur connecté
                        .requestMatchers(adresse("/membres"), adresse("/membres/**"), adresse("/messagerie/**"),
                                adresse("/positions"), adresse("/positions/**"), adresse("/notifications"),
                                adresse("/notifications/**")).authenticated()
                        // Signalements : envoi par tout utilisateur connecté, lecture et traitement par l'ADMIN
                        .requestMatchers(adresse(HttpMethod.POST, "/signalements")).authenticated()
                        .requestMatchers(adresse("/signalements"), adresse("/signalements/**")).hasRole("ADMIN")
                        .anyRequest().authenticated())
                .oauth2ResourceServer(serveur -> serveur
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(convertisseurJeton()))
                        .bearerTokenResolver(lecteurJeton())
                        .authenticationEntryPoint(erreurs)
                        .accessDeniedHandler(erreurs))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(erreurs)
                        .accessDeniedHandler(erreurs))
                // Statut « en ligne » : noté juste après la lecture du jeton.
                .addFilterAfter(new FiltreActivite(serviceActivite), BearerTokenAuthenticationFilter.class);
        return http.build();
    }

    /** Signe les jetons d'accès (HMAC-SHA256). */
    @Bean
    public JwtEncoder encodeurJwt() {
        return NimbusJwtEncoder.withSecretKey(cle).algorithm(MacAlgorithm.HS256).build();
    }

    /**
     * Vérifie les jetons reçus : signature, émetteur et date d'expiration
     * (aucune tolérance au-delà des 15 minutes).
     */
    @Bean
    public JwtDecoder decodeurJwt() {
        NimbusJwtDecoder decodeur = NimbusJwtDecoder.withSecretKey(cle).macAlgorithm(MacAlgorithm.HS256).build();
        decodeur.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                new JwtTimestampValidator(Duration.ZERO),
                new JwtIssuerValidator(ServiceJetonAcces.EMETTEUR)));
        return decodeur;
    }

    /**
     * Hachage des mots de passe : BCrypt, coût 12, avec au plus un calcul par
     * processeur en même temps (503 au-delà de 10 s d'attente).
     */
    @Bean
    public PasswordEncoder encodeurMotDePasse() {
        return new EncodeurMotDePasseLimite(new BCryptPasswordEncoder(COUT_BCRYPT));
    }

    /** Heure courante, remplaçable dans les tests unitaires. */
    @Bean
    public Clock horloge() {
        return Clock.systemDefaultZone();
    }

    /**
     * Transforme le jeton en utilisateur connecté : le nom (principal.getName())
     * est l'adresse e-mail (claim "sub") et le rôle devient l'autorité
     * ROLE_ADMIN ou ROLE_PARTICIPANT, pour hasRole(...) et @PreAuthorize.
     */
    static JwtAuthenticationConverter convertisseurJeton() {
        JwtGrantedAuthoritiesConverter roles = new JwtGrantedAuthoritiesConverter();
        roles.setAuthoritiesClaimName(CLAIM_ROLE);
        roles.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter convertisseur = new JwtAuthenticationConverter();
        convertisseur.setJwtGrantedAuthoritiesConverter(roles);
        return convertisseur;
    }

    /**
     * Le jeton est ignoré sur les adresses publiques : un jeton expiré envoyé par
     * le front ne doit pas empêcher la connexion ou le renouvellement.
     */
    private static BearerTokenResolver lecteurJeton() {
        DefaultBearerTokenResolver lecteur = new DefaultBearerTokenResolver();
        return requete -> ADRESSES_PUBLIQUES.matches(requete) ? null : lecteur.resolve(requete);
    }

    /** Clé HMAC tirée du secret ; refuse un secret trop court pour HS256. */
    static SecretKey cle(String secret) {
        byte[] octets = secret == null ? new byte[0] : secret.getBytes(StandardCharsets.UTF_8);
        if (octets.length < 32) {
            throw new IllegalStateException(
                    "app.jwt.secret (JWT_SECRET) doit contenir au moins 32 caractères.");
        }
        return new SecretKeySpec(octets, "HmacSHA256");
    }

    private static RequestMatcher adresse(String modele) {
        return PathPatternRequestMatcher.withDefaults().matcher(modele);
    }

    private static RequestMatcher adresse(HttpMethod methode, String modele) {
        return PathPatternRequestMatcher.withDefaults().matcher(methode, modele);
    }
}
