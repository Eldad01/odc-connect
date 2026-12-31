package com.odc.backend.exception;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Gestionnaire d'erreurs centralisé : toutes les erreurs sortent au même format JSON.
 * Les erreurs 401 et 403 de Spring Security y arrivent aussi (GestionnaireErreursSecurite).
 */
@RestControllerAdvice
public class GestionnaireErreurs {

    private static final Logger journal = LoggerFactory.getLogger(GestionnaireErreurs.class);

    /** Erreurs métier : 400, 404, 409, 410. */
    @ExceptionHandler(ExceptionMetier.class)
    public ResponseEntity<ReponseErreur> erreurMetier(ExceptionMetier e) {
        return reponse(e.getStatut(), e.getMessage());
    }

    /**
     * 503 : trop de calculs de mot de passe en même temps. Même format que les
     * autres erreurs, avec l'en-tête Retry-After (en secondes).
     */
    @ExceptionHandler(ServiceSurchargeException.class)
    public ResponseEntity<ReponseErreur> surcharge(ServiceSurchargeException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(ServiceSurchargeException.REESSAYER_APRES_SECONDES))
                .body(ReponseErreur.de(HttpStatus.SERVICE_UNAVAILABLE.value(), e.getMessage()));
    }

    /** 429 : trop de requêtes sur une route publique ; Retry-After dit quand réessayer. */
    @ExceptionHandler(TropDeRequetesException.class)
    public ResponseEntity<ReponseErreur> tropDeRequetes(TropDeRequetesException e) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(e.getReessayerApresSecondes()))
                .body(ReponseErreur.de(HttpStatus.TOO_MANY_REQUESTS.value(), e.getMessage()));
    }

    /** 400 : champs invalides (@Valid sur un DTO). */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ReponseErreur> validation(MethodArgumentNotValidException e) {
        List<ErreurChamp> champs = e.getBindingResult().getFieldErrors().stream()
                .map(f -> new ErreurChamp(f.getField(), f.getDefaultMessage()))
                .toList();
        return ResponseEntity.badRequest()
                .body(ReponseErreur.de(400, "Certains champs sont invalides.", champs));
    }

    /** 400 : corps JSON absent ou mal écrit. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ReponseErreur> corpsIllisible(HttpMessageNotReadableException e) {
        return reponse(HttpStatus.BAD_REQUEST, "Le corps de la requête est absent ou mal formé.");
    }

    /** 400 : paramètre de mauvais type, par exemple /offres/abc. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ReponseErreur> mauvaisType(MethodArgumentTypeMismatchException e) {
        return reponse(HttpStatus.BAD_REQUEST, "Le paramètre « " + e.getName() + " » a une valeur invalide.");
    }

    /** 400 : paramètre obligatoire manquant. */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ReponseErreur> parametreManquant(MissingServletRequestParameterException e) {
        return reponse(HttpStatus.BAD_REQUEST, "Le paramètre « " + e.getParameterName() + " » est obligatoire.");
    }

    /** 400 : fichier obligatoire manquant dans une requête multipart. */
    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<ReponseErreur> fichierManquant(MissingServletRequestPartException e) {
        return reponse(HttpStatus.BAD_REQUEST, "Le fichier est obligatoire.");
    }

    /**
     * 400 : fichier plus gros que la limite multipart (10 Mo). Le message annonce
     * la vraie limite de l'envoi : 10 Mo pour une attestation (adresses /moi/),
     * 5 Mo pour l'importation des participants.
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ReponseErreur> fichierTropVolumineux(MaxUploadSizeExceededException e,
            HttpServletRequest requete) {
        boolean attestation = requete != null && requete.getRequestURI() != null
                && requete.getRequestURI().startsWith("/moi/");
        return reponse(HttpStatus.BAD_REQUEST,
                attestation ? "Le fichier ne doit pas dépasser 10 Mo." : "Le fichier ne doit pas dépasser 5 Mo.");
    }

    /** 400 : requête multipart mal formée. */
    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<ReponseErreur> requeteMultipartIllisible(MultipartException e) {
        return reponse(HttpStatus.BAD_REQUEST, "Le fichier envoyé est illisible.");
    }

    /** 415 : contenu qui n'est pas au bon format (multipart ou JSON). */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ReponseErreur> typeContenuRefuse(HttpMediaTypeNotSupportedException e,
            HttpServletRequest requete) {
        String uri = requete == null ? null : requete.getRequestURI();
        boolean json = uri != null && uri.startsWith("/periodes/");
        return reponse(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                json ? "Le contenu de la requête doit être au format JSON."
                        : "Le contenu de la requête doit être au format multipart/form-data.");
    }

    /** 401 : utilisateur non connecté (jeton d'accès absent, invalide ou expiré). */
    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ReponseErreur> nonConnecte(AuthenticationException e) {
        return reponse(HttpStatus.UNAUTHORIZED,
                "Vous devez être connecté : jeton d'accès absent, invalide ou expiré.");
    }

    /** 403 : utilisateur connecté sans le droit demandé (rôle, @PreAuthorize). */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ReponseErreur> accesRefuse(AccessDeniedException e) {
        return reponse(HttpStatus.FORBIDDEN, "Accès refusé : vous n'avez pas le droit d'effectuer cette action.");
    }

    /** 404 : adresse inconnue. */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ReponseErreur> adresseInconnue(NoResourceFoundException e) {
        return reponse(HttpStatus.NOT_FOUND, "Cette adresse n'existe pas.");
    }

    /** 405 : méthode HTTP non prévue sur cette adresse. */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ReponseErreur> methodeRefusee(HttpRequestMethodNotSupportedException e) {
        return reponse(HttpStatus.METHOD_NOT_ALLOWED, "Méthode " + e.getMethod() + " non autorisée sur cette adresse.");
    }

    /**
     * 409 : la base refuse l'opération (doublon, élément encore utilisé). Le
     * journal ne donne que le nom de la contrainte : le message de PostgreSQL
     * contient la valeur refusée (adresse e-mail, téléphone…), qui ne doit
     * jamais être écrite dans les journaux.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ReponseErreur> conflitBase(DataIntegrityViolationException e) {
        journal.warn("Contrainte de la base non respectée : {}", contrainte(e));
        return reponse(HttpStatus.CONFLICT, "Opération impossible : elle entre en conflit avec des données existantes.");
    }

    /** Nom de la contrainte refusée, ou à défaut le type de l'erreur (jamais son message). */
    static String contrainte(DataIntegrityViolationException e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof org.hibernate.exception.ConstraintViolationException violation
                    && violation.getConstraintName() != null) {
                return violation.getConstraintName();
            }
        }
        return e.getMostSpecificCause().getClass().getSimpleName();
    }

    /** 500 : erreur imprévue. Le détail va dans les journaux, jamais dans la réponse. */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ReponseErreur> erreurImprevue(Exception e) {
        journal.error("Erreur imprévue", e);
        return reponse(HttpStatus.INTERNAL_SERVER_ERROR, "Une erreur interne est survenue. Réessayez plus tard.");
    }

    private ResponseEntity<ReponseErreur> reponse(HttpStatus statut, String message) {
        return ResponseEntity.status(statut).body(ReponseErreur.de(statut.value(), message));
    }
}
