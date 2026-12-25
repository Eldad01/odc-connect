package com.odc.backend.securite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.odc.backend.exception.ServiceSurchargeException;

/** Limite des calculs BCrypt simultanés (un par processeur, 10 s d'attente, 503 au-delà). */
class EncodeurMotDePasseLimiteTest {

    /** Encodeur de test : chaque calcul attend que le test le libère. */
    private final CountDownLatch liberation = new CountDownLatch(1);
    private final AtomicInteger calculsEnCours = new AtomicInteger();
    private final AtomicInteger calculsMaxObserves = new AtomicInteger();
    private final ExecutorService executeur = Executors.newCachedThreadPool();

    private final PasswordEncoder encodeurBloquant = new PasswordEncoder() {
        @Override
        public String encode(CharSequence motDePasse) {
            calculer();
            return "empreinte";
        }

        @Override
        public boolean matches(CharSequence motDePasse, String empreinte) {
            calculer();
            return true;
        }

        private void calculer() {
            calculsMaxObserves.accumulateAndGet(calculsEnCours.incrementAndGet(), Math::max);
            try {
                liberation.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                calculsEnCours.decrementAndGet();
            }
        }
    };

    @AfterEach
    void arreter() {
        liberation.countDown();
        executeur.shutdownNow();
    }

    @Test
    void parDefautUnCalculParProcesseurEtDixSecondesDAttente() {
        EncodeurMotDePasseLimite encodeur = new EncodeurMotDePasseLimite(encodeurBloquant);

        assertThat(encodeur.calculsSimultanesMax())
                .isEqualTo(Math.max(1, Runtime.getRuntime().availableProcessors()));
        assertThat(EncodeurMotDePasseLimite.ATTENTE_MAX).isEqualTo(Duration.ofSeconds(10));
    }

    @Test
    void auMoinsUnCalculEstPermis() {
        assertThat(new EncodeurMotDePasseLimite(encodeurBloquant, 0, Duration.ofSeconds(1)).calculsSimultanesMax())
                .isEqualTo(1);
    }

    @Test
    void jamaisPlusDeCalculsSimultanesQueLaLimite() throws Exception {
        EncodeurMotDePasseLimite encodeur = new EncodeurMotDePasseLimite(encodeurBloquant, 2, Duration.ofSeconds(5));
        List<Future<Boolean>> calculs = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            calculs.add(executeur.submit(() -> encodeur.matches("secret", "empreinte")));
        }
        Thread.sleep(300);
        assertThat(calculsEnCours.get()).isEqualTo(2);

        liberation.countDown();
        for (Future<Boolean> calcul : calculs) {
            assertThat(calcul.get(10, TimeUnit.SECONDS)).isTrue();
        }
        assertThat(calculsMaxObserves.get()).isEqualTo(2);
    }

    @Test
    void apresLAttenteMaximaleLaRequeteRecoitUneErreur503() throws Exception {
        EncodeurMotDePasseLimite encodeur = new EncodeurMotDePasseLimite(encodeurBloquant, 1,
                Duration.ofMillis(200));
        executeur.submit(() -> encodeur.matches("secret", "empreinte"));
        Thread.sleep(100);

        long debut = System.nanoTime();
        assertThatThrownBy(() -> encodeur.encode("secret"))
                .isInstanceOf(ServiceSurchargeException.class)
                .hasMessage("Trop de connexions en même temps, réessayez dans quelques secondes.");
        assertThat(Duration.ofNanos(System.nanoTime() - debut)).isGreaterThanOrEqualTo(Duration.ofMillis(150));
    }

    @Test
    void auDelaDeCinquanteAttentesLaRequeteEstRefuseeTouteDeSuite() throws Exception {
        EncodeurMotDePasseLimite encodeur = new EncodeurMotDePasseLimite(encodeurBloquant, 1, Duration.ofSeconds(5));
        executeur.submit(() -> encodeur.matches("secret", "empreinte"));
        for (int i = 0; i < EncodeurMotDePasseLimite.ATTENTES_SIMULTANEES_MAX; i++) {
            executeur.submit(() -> encodeur.matches("secret", "empreinte"));
        }
        Thread.sleep(500);

        long debut = System.nanoTime();
        assertThatThrownBy(() -> encodeur.matches("secret", "empreinte"))
                .isInstanceOf(ServiceSurchargeException.class);
        // Refus immédiat, sans attendre les 5 secondes
        assertThat(Duration.ofNanos(System.nanoTime() - debut)).isLessThan(Duration.ofSeconds(1));
    }

    @Test
    void laPlaceEstRendueMemeSiLeCalculEchoue() {
        PasswordEncoder enErreur = new PasswordEncoder() {
            @Override
            public String encode(CharSequence motDePasse) {
                throw new IllegalStateException("panne");
            }

            @Override
            public boolean matches(CharSequence motDePasse, String empreinte) {
                return true;
            }
        };
        EncodeurMotDePasseLimite encodeur = new EncodeurMotDePasseLimite(enErreur, 1, Duration.ofMillis(100));

        assertThatThrownBy(() -> encodeur.encode("secret")).isInstanceOf(IllegalStateException.class);
        assertThat(encodeur.matches("secret", "empreinte")).isTrue();
    }
}
