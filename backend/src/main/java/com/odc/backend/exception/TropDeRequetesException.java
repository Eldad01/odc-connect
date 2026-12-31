package com.odc.backend.exception;

import org.springframework.http.HttpStatus;

/**
 * 429 : trop de requêtes depuis la même adresse sur une route publique ; la
 * réponse porte l'en-tête Retry-After (voir GestionnaireErreurs).
 */
public class TropDeRequetesException extends ExceptionMetier {

    private final long reessayerApresSecondes;

    public TropDeRequetesException(String message, long reessayerApresSecondes) {
        super(HttpStatus.TOO_MANY_REQUESTS, message);
        this.reessayerApresSecondes = reessayerApresSecondes;
    }

    public long getReessayerApresSecondes() {
        return reessayerApresSecondes;
    }
}
