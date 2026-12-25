package com.odc.backend.securite;

import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.odc.backend.exception.ServiceSurchargeException;

/**
 * Encodeur de mots de passe qui limite le nombre de calculs BCrypt simultanés.
 * <p>
 * Un calcul BCrypt (coût 12) occupe un processeur environ 0,3 s : au-delà d'un
 * calcul par processeur, les calculs se ralentissent tous et saturent la machine.
 * <ul>
 * <li>Au plus un calcul par processeur disponible (au moins 1) en même temps.</li>
 * <li>Au-delà, la requête attend 10 secondes au plus qu'un calcul se termine,
 * puis reçoit 503 « Trop de connexions en même temps… » avec Retry-After: 5.</li>
 * <li>Au plus 50 requêtes attendent en même temps ; les suivantes reçoivent 503
 * tout de suite. Ainsi, les connexions en attente n'occupent jamais tous les fils
 * du serveur web (200 par défaut) et les autres requêtes de l'application ne sont
 * pas bloquées.</li>
 * </ul>
 * Aucune connexion à la base n'est tenue pendant l'attente ni pendant le calcul
 * (voir ServiceAuthentification et ServiceMotDePasse).
 */
public class EncodeurMotDePasseLimite implements PasswordEncoder {

    static final String MESSAGE_SURCHARGE = "Trop de connexions en même temps, réessayez dans quelques secondes.";
    static final Duration ATTENTE_MAX = Duration.ofSeconds(10);
    static final int ATTENTES_SIMULTANEES_MAX = 50;

    private static final Logger journal = LoggerFactory.getLogger(EncodeurMotDePasseLimite.class);

    private final PasswordEncoder encodeur;
    private final Semaphore calculsEnCours;
    private final int calculsSimultanesMax;
    private final AtomicInteger attentes = new AtomicInteger();
    /** Non final : les tests d'intégration le raccourcissent pour ne pas attendre 10 s. */
    private volatile Duration attenteMax;

    /** Limite par défaut : un calcul par processeur disponible, 10 secondes d'attente au plus. */
    public EncodeurMotDePasseLimite(PasswordEncoder encodeur) {
        this(encodeur, calculsSimultanesParDefaut(), ATTENTE_MAX);
    }

    EncodeurMotDePasseLimite(PasswordEncoder encodeur, int calculsSimultanesMax, Duration attenteMax) {
        this.encodeur = encodeur;
        this.calculsSimultanesMax = Math.max(1, calculsSimultanesMax);
        this.calculsEnCours = new Semaphore(this.calculsSimultanesMax, true);
        this.attenteMax = attenteMax;
    }

    /** Nombre de processeurs disponibles pour la JVM, au moins 1. */
    static int calculsSimultanesParDefaut() {
        return Math.max(1, Runtime.getRuntime().availableProcessors());
    }

    int calculsSimultanesMax() {
        return calculsSimultanesMax;
    }

    @Override
    public String encode(CharSequence motDePasse) {
        return limiter(() -> encodeur.encode(motDePasse));
    }

    @Override
    public boolean matches(CharSequence motDePasse, String empreinte) {
        return limiter(() -> encodeur.matches(motDePasse, empreinte));
    }

    @Override
    public boolean upgradeEncoding(String empreinte) {
        return encodeur.upgradeEncoding(empreinte);
    }

    private <T> T limiter(Supplier<T> calcul) {
        if (!calculsEnCours.tryAcquire()) {
            attendreUnePlace();
        }
        try {
            return calcul.get();
        } finally {
            calculsEnCours.release();
        }
    }

    /** Attend qu'un calcul se termine (10 s au plus), ou lève ServiceSurchargeException. */
    private void attendreUnePlace() {
        if (attentes.incrementAndGet() > ATTENTES_SIMULTANEES_MAX) {
            attentes.decrementAndGet();
            journal.warn("BCrypt : {} requêtes attendent déjà, requête refusée (503)", ATTENTES_SIMULTANEES_MAX);
            throw new ServiceSurchargeException(MESSAGE_SURCHARGE);
        }
        try {
            if (!calculsEnCours.tryAcquire(attenteMax.toMillis(), TimeUnit.MILLISECONDS)) {
                journal.warn("BCrypt : aucune place libérée en {} ms, requête refusée (503)", attenteMax.toMillis());
                throw new ServiceSurchargeException(MESSAGE_SURCHARGE);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ServiceSurchargeException(MESSAGE_SURCHARGE);
        } finally {
            attentes.decrementAndGet();
        }
    }
}
