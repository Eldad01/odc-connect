package com.odc.backend.exception;

import org.springframework.http.HttpStatus;

/**
 * 403 : l'utilisateur connecté n'a pas le droit d'effectuer cette action
 * (RG 15 : attestation réservée à son propriétaire et aux administrateurs).
 * En attendant la sécurité d'Isabel, les services vérifient le rôle et
 * lèvent cette exception ; elle passe par le format commun de ReponseErreur.
 */
public class AccesRefuseException extends ExceptionMetier {

    public AccesRefuseException(String message) {
        super(HttpStatus.FORBIDDEN, message);
    }
}
