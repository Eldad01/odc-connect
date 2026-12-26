package com.odc.backend.securite;

import java.io.IOException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import com.odc.backend.service.ServiceActivite;
import com.odc.backend.service.ServiceUtilisateurConnecte;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Après l'authentification par jeton, note l'activité de l'utilisateur
 * connecté pour le statut « en ligne » (au plus une fois par minute, voir
 * ServiceActivite). Les adresses /auth/** et les visiteurs non connectés sont
 * ignorés. Ce filtre n'est pas un bean : il n'existe que dans la chaîne de
 * ConfigurationSecurite.
 */
class FiltreActivite extends OncePerRequestFilter {

    private static final Logger journal = LoggerFactory.getLogger(FiltreActivite.class);

    private final ServiceActivite serviceActivite;

    FiltreActivite(ServiceActivite serviceActivite) {
        this.serviceActivite = serviceActivite;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest requete) {
        String adresse = requete.getRequestURI().substring(requete.getContextPath().length());
        return adresse.equals("/auth") || adresse.startsWith("/auth/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest requete, HttpServletResponse reponse, FilterChain suite)
            throws ServletException, IOException {
        Authentication authentification = SecurityContextHolder.getContext().getAuthentication();
        if (authentification != null && authentification.isAuthenticated()
                && !(authentification instanceof AnonymousAuthenticationToken)) {
            try {
                serviceActivite.enregistrer(authentification.getName(),
                        ServiceUtilisateurConnecte.identifiantDuJeton(authentification));
            } catch (RuntimeException erreur) {
                // Le statut « en ligne » ne doit jamais empêcher la requête d'aboutir.
                journal.warn("Activité non enregistrée : {}", erreur.getClass().getSimpleName());
            }
        }
        suite.doFilter(requete, reponse);
    }
}
