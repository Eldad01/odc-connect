package com.odc.backend.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Construit les liens envoyés par e-mail à partir de l'adresse du front
 * (propriété app.frontend.url, http://localhost:4200 par défaut).
 */
@Component
public class LiensFrontend {

    private final String urlFrontend;

    public LiensFrontend(@Value("${app.frontend.url:http://localhost:4200}") String urlFrontend) {
        this.urlFrontend = urlFrontend;
    }

    /** Lien qui permet au participant de créer son mot de passe (US 01). */
    public String activation(String jeton) {
        return construire("/activation", jeton);
    }

    /** Lien de réinitialisation du mot de passe (US 01, US 07). */
    public String reinitialisation(String jeton) {
        return construire("/nouveau-mot-de-passe", jeton);
    }

    /**
     * Lien d'inscription par invitation : le jeton est dans le fragment (#jeton=…),
     * que le navigateur n'envoie jamais au serveur ni dans les journaux d'accès.
     */
    public String inscription(String jeton) {
        return UriComponentsBuilder.fromUriString(urlFrontend)
                .path("/inscription")
                .fragment("jeton=" + jeton)
                .build()
                .toUriString();
    }

    private String construire(String chemin, String jeton) {
        return UriComponentsBuilder.fromUriString(urlFrontend)
                .path(chemin)
                .queryParam("token", jeton)
                .build()
                .encode()
                .toUriString();
    }
}
