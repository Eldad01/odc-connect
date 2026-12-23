package com.odc.backend.securite;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerExceptionResolver;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Erreurs levées par Spring Security avant d'arriver aux contrôleurs :
 * 401 (pas connecté, jeton absent, invalide ou expiré) et 403 (pas le droit).
 * Elles sont confiées à GestionnaireErreurs pour sortir au format commun
 * de ReponseErreur, comme toutes les autres erreurs de l'API.
 */
@Component
public class GestionnaireErreursSecurite implements AuthenticationEntryPoint, AccessDeniedHandler {

    private final HandlerExceptionResolver resolveur;

    public GestionnaireErreursSecurite(
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolveur) {
        this.resolveur = resolveur;
    }

    /** 401 : utilisateur non connecté. */
    @Override
    public void commence(HttpServletRequest requete, HttpServletResponse reponse,
            AuthenticationException erreur) {
        resolveur.resolveException(requete, reponse, null, erreur);
    }

    /** 403 : utilisateur connecté sans le rôle demandé. */
    @Override
    public void handle(HttpServletRequest requete, HttpServletResponse reponse,
            AccessDeniedException erreur) {
        resolveur.resolveException(requete, reponse, null, erreur);
    }
}
