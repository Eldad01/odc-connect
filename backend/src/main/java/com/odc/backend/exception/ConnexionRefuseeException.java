package com.odc.backend.exception;

import org.springframework.http.HttpStatus;

/**
 * 401 : connexion refusée (adresse ou mot de passe incorrect) ou session
 * expirée (jeton de renouvellement absent, expiré ou déjà utilisé).
 */
public class ConnexionRefuseeException extends ExceptionMetier {

    public ConnexionRefuseeException(String message) {
        super(HttpStatus.UNAUTHORIZED, message);
    }
}
