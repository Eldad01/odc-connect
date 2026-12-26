package com.odc.backend.exception;

import org.springframework.http.HttpStatus;

/**
 * 503 : trop de calculs de mot de passe (BCrypt) en même temps. La réponse porte
 * l'en-tête Retry-After (voir GestionnaireErreurs) : le client réessaie un peu plus tard.
 */
public class ServiceSurchargeException extends ExceptionMetier {

    /** Délai conseillé avant de réessayer, en secondes (en-tête Retry-After). */
    public static final int REESSAYER_APRES_SECONDES = 5;

    public ServiceSurchargeException(String message) {
        super(HttpStatus.SERVICE_UNAVAILABLE, message);
    }
}
