package com.odc.backend.securite;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import com.odc.backend.entite.Utilisateur;

/**
 * Crée le jeton d'accès JWT d'un utilisateur, valable 15 minutes (section 4.2).
 * Contenu du jeton :
 * <ul>
 * <li>"sub" : l'adresse e-mail (c'est principal.getName() dans les contrôleurs) ;</li>
 * <li>"id" : l'identifiant de l'utilisateur ;</li>
 * <li>"role" : ADMIN ou PARTICIPANT.</li>
 * </ul>
 */
@Service
public class ServiceJetonAcces {

    /** Durée de vie du jeton d'accès. */
    public static final Duration DUREE = Duration.ofMinutes(15);

    /** Émetteur écrit dans le jeton et vérifié à la lecture. */
    static final String EMETTEUR = "odc-connect";

    static final String CLAIM_ID = "id";

    private final JwtEncoder encodeur;
    private final Clock horloge;

    public ServiceJetonAcces(JwtEncoder encodeur, Clock horloge) {
        this.encodeur = encodeur;
        this.horloge = horloge;
    }

    public String creer(Utilisateur utilisateur) {
        Instant maintenant = horloge.instant();
        JwtClaimsSet contenu = JwtClaimsSet.builder()
                .issuer(EMETTEUR)
                .subject(utilisateur.getEmail())
                .claim(CLAIM_ID, utilisateur.getId())
                .claim(ConfigurationSecurite.CLAIM_ROLE, utilisateur.getRole().name())
                .issuedAt(maintenant)
                .expiresAt(maintenant.plus(DUREE))
                .build();
        JwsHeader entete = JwsHeader.with(MacAlgorithm.HS256).build();
        return encodeur.encode(JwtEncoderParameters.from(entete, contenu)).getTokenValue();
    }
}
