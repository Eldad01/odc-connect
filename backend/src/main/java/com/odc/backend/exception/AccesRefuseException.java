package com.odc.backend.exception;

import org.springframework.http.HttpStatus;

/** 403 : l'utilisateur connecté n'a pas le droit d'effectuer cette action. */
public class AccesRefuseException extends ExceptionMetier {

    public AccesRefuseException(String message) {
        super(HttpStatus.FORBIDDEN, message);
    }
}
