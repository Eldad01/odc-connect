package com.odc.backend.exception;

import org.springframework.http.HttpStatus;

/** 423 : compte bloqué 15 minutes après 5 échecs de connexion (section 4.2). */
public class CompteBloqueException extends ExceptionMetier {

    public CompteBloqueException(String message) {
        super(HttpStatus.LOCKED, message);
    }
}
