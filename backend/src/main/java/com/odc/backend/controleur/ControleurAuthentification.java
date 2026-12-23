package com.odc.backend.controleur;

import java.security.Principal;
import java.time.Duration;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.odc.backend.dto.ConnexionRequete;
import com.odc.backend.dto.JetonAccesReponse;
import com.odc.backend.service.ServiceAuthentification;
import com.odc.backend.service.ServiceAuthentification.SessionOuverte;

import jakarta.validation.Valid;

/**
 * Endpoints /auth : connexion, renouvellement et déconnexion (section 4.2).
 * Le jeton de renouvellement voyage dans un cookie HttpOnly, Secure, SameSite=Strict :
 * le JavaScript du front ne peut pas le lire, le navigateur l'envoie tout seul.
 */
@RestController
@RequestMapping("/auth")
public class ControleurAuthentification {

    /** Nom du cookie qui contient le jeton de renouvellement. */
    public static final String COOKIE_RENOUVELLEMENT = "jeton_renouvellement";

    private static final Duration DUREE_COOKIE = Duration.ofDays(7);

    private final ServiceAuthentification serviceAuthentification;

    public ControleurAuthentification(ServiceAuthentification serviceAuthentification) {
        this.serviceAuthentification = serviceAuthentification;
    }

    /** Public : vérifie l'adresse et le mot de passe d'un compte actif. */
    @PostMapping("/connexion")
    public ResponseEntity<JetonAccesReponse> connecter(@Valid @RequestBody ConnexionRequete requete) {
        return reponseSession(serviceAuthentification.connecter(requete));
    }

    /** Public : nouveau jeton d'accès à partir du cookie de renouvellement. */
    @PostMapping("/renouvellement")
    public ResponseEntity<JetonAccesReponse> renouveler(
            @CookieValue(name = COOKIE_RENOUVELLEMENT, required = false) String jetonRenouvellement) {
        return reponseSession(serviceAuthentification.renouveler(jetonRenouvellement));
    }

    /** Connecté : invalide les jetons de renouvellement et efface le cookie. */
    @PostMapping("/deconnexion")
    public ResponseEntity<Void> deconnecter(Principal principal) {
        serviceAuthentification.deconnecter(principal);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO).toString())
                .build();
    }

    private static ResponseEntity<JetonAccesReponse> reponseSession(SessionOuverte session) {
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie(session.jetonRenouvellement(), DUREE_COOKIE).toString())
                .body(session.acces());
    }

    /**
     * Chemin "/" : en recette et en production, l'API est servie sous /api
     * (nginx), le cookie doit donc valoir pour toutes les adresses.
     */
    private static ResponseCookie cookie(String valeur, Duration duree) {
        return ResponseCookie.from(COOKIE_RENOUVELLEMENT, valeur)
                .httpOnly(true)
                .secure(true)
                .sameSite("Strict")
                .path("/")
                .maxAge(duree)
                .build();
    }
}
