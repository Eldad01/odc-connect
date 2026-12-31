package com.odc.backend.controleur;

import java.security.Principal;
import java.time.Duration;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.odc.backend.dto.ConnexionRequete;
import com.odc.backend.dto.JetonAccesReponse;
import com.odc.backend.dto.MessageReponse;
import com.odc.backend.dto.MotDePasseOublieRequete;
import com.odc.backend.dto.MotDePasseRequete;
import com.odc.backend.service.ServiceAuthentification;
import com.odc.backend.service.ServiceAuthentification.SessionOuverte;
import com.odc.backend.service.ServiceMotDePasse;

import jakarta.validation.Valid;

/**
 * Endpoints /auth : connexion, renouvellement, déconnexion (section 4.2)
 * activation du compte (US 01) et mot de passe oublié (US 07).
 * Le jeton de renouvellement voyage dans un cookie HttpOnly, Secure, SameSite=Strict :
 * le JavaScript du front ne peut pas le lire, le navigateur l'envoie tout seul.
 */
@RestController
@RequestMapping("/auth")
public class ControleurAuthentification {

    /** Nom du cookie qui contient le jeton de renouvellement. */
    public static final String COOKIE_RENOUVELLEMENT = "jeton_renouvellement";

    private final ServiceAuthentification serviceAuthentification;
    private final ServiceMotDePasse serviceMotDePasse;

    public ControleurAuthentification(ServiceAuthentification serviceAuthentification,
            ServiceMotDePasse serviceMotDePasse) {
        this.serviceAuthentification = serviceAuthentification;
        this.serviceMotDePasse = serviceMotDePasse;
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

    /** Public : crée le mot de passe et active le compte avec le lien de l'invitation (US 01). */
    @PostMapping("/activation")
    public MessageReponse activer(@Valid @RequestBody MotDePasseRequete requete) {
        return serviceMotDePasse.activer(requete);
    }

    /** Public : envoie un lien de réinitialisation ; réponse identique que l'adresse existe ou non (US 07). */
    @PostMapping("/mot-de-passe-oublie")
    public MessageReponse demanderReinitialisation(@Valid @RequestBody MotDePasseOublieRequete requete) {
        return serviceMotDePasse.demanderReinitialisation(requete.email());
    }

    /** Public : enregistre le nouveau mot de passe avec le lien reçu par e-mail (US 07). */
    @PostMapping("/nouveau-mot-de-passe")
    public MessageReponse reinitialiser(@Valid @RequestBody MotDePasseRequete requete) {
        return serviceMotDePasse.reinitialiser(requete);
    }

    private static ResponseEntity<JetonAccesReponse> reponseSession(SessionOuverte session) {
        return reponseSession(session, HttpStatus.OK);
    }

    /** Réponse d'une session ouverte : jeton d'accès et cookie de renouvellement (aussi après une inscription). */
    static ResponseEntity<JetonAccesReponse> reponseSession(SessionOuverte session, HttpStatus statut) {
        return ResponseEntity.status(statut)
                .header(HttpHeaders.SET_COOKIE, cookie(session.jetonRenouvellement(), session.dureeCookie()).toString())
                .body(session.acces());
    }

    /**
     * Chemin "/" : en recette et en production, l'API est servie sous /api
     * (nginx), le cookie doit donc valoir pour toutes les adresses.
     * Durée null : cookie de session (sans Max-Age), effacé à la fermeture du
     * navigateur (« Se souvenir de moi » décoché).
     */
    private static ResponseCookie cookie(String valeur, Duration duree) {
        ResponseCookie.ResponseCookieBuilder cookie = ResponseCookie.from(COOKIE_RENOUVELLEMENT, valeur)
                .httpOnly(true)
                .secure(true)
                .sameSite("Strict")
                .path("/");
        if (duree != null) {
            cookie.maxAge(duree);
        }
        return cookie.build();
    }
}
