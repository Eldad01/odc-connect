package com.odc.backend.securite;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

import com.odc.backend.exception.TropDeRequetesException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Limite les routes publiques des invitations (vérification et inscription) à
 * N requêtes par minute et par adresse IP (20 par défaut) ; au-delà : 429 avec
 * Retry-After. Mémoire bornée : 10 000 adresses au plus, les fenêtres de plus
 * d'une minute sont effacées. Si la mémoire est pleine d'adresses récentes, une
 * nouvelle adresse est refusée (429) plutôt que laissée sans limite.
 */
public class LimiteRequetesInvitations extends OncePerRequestFilter {

    static final Duration FENETRE = Duration.ofMinutes(1);
    static final int ADRESSES_MAX = 10_000;
    static final String MESSAGE = "Trop de tentatives depuis votre adresse : réessayez dans une minute.";

    private final AdresseClient adresseClient;
    private final HandlerExceptionResolver resolveur;
    private final Clock horloge;
    private final int requetesParMinute;
    private final Map<String, Fenetre> fenetres = new ConcurrentHashMap<>();

    /** Nombre de requêtes d'une adresse depuis le début de sa fenêtre d'une minute. */
    private record Fenetre(Instant debut, int nombre) {
    }

    public LimiteRequetesInvitations(AdresseClient adresseClient,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolveur, Clock horloge,
            @Value("${app.invitations.requetes-par-minute:20}") int requetesParMinute) {
        this.adresseClient = adresseClient;
        this.resolveur = resolveur;
        this.horloge = horloge;
        this.requetesParMinute = requetesParMinute;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest requete) {
        String chemin = requete.getRequestURI().substring(requete.getContextPath().length());
        return !"POST".equals(requete.getMethod())
                || !("/invitations/verification".equals(chemin) || "/invitations/inscription".equals(chemin));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest requete, HttpServletResponse reponse, FilterChain chaine)
            throws ServletException, IOException {
        long attente = compter(adresseClient.de(requete));
        if (attente > 0) {
            resolveur.resolveException(requete, reponse, null, new TropDeRequetesException(MESSAGE, attente));
            return;
        }
        chaine.doFilter(requete, reponse);
    }

    /** Compte une requête de cette adresse ; renvoie 0 si elle passe, sinon les secondes à attendre. */
    long compter(String adresse) {
        Instant maintenant = horloge.instant();
        if (!fenetres.containsKey(adresse) && fenetres.size() >= ADRESSES_MAX) {
            fenetres.entrySet().removeIf(e -> !e.getValue().debut().plus(FENETRE).isAfter(maintenant));
            if (fenetres.size() >= ADRESSES_MAX) {
                return FENETRE.toSeconds();
            }
        }
        Fenetre fenetre = fenetres.compute(adresse, (cle, actuelle) ->
                actuelle == null || !actuelle.debut().plus(FENETRE).isAfter(maintenant)
                        ? new Fenetre(maintenant, 1)
                        : new Fenetre(actuelle.debut(), actuelle.nombre() + 1));
        if (fenetre.nombre() <= requetesParMinute) {
            return 0;
        }
        long restant = Duration.between(maintenant, fenetre.debut().plus(FENETRE)).toSeconds();
        return Math.max(1, restant);
    }

    int nombreDAdresses() {
        return fenetres.size();
    }
}
