package com.odc.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.odc.backend.depot.JetonDepot;
import com.odc.backend.entite.Jeton;
import com.odc.backend.entite.Role;
import com.odc.backend.entite.StatutCompte;
import com.odc.backend.entite.TypeJeton;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.LienExpireException;
import com.odc.backend.exception.RequeteInvalideException;

/** Tests unitaires de la version réelle de ServiceJeton (tâche 2). */
@ExtendWith(MockitoExtension.class)
class ServiceJetonReelTest {

    /** Heure fixe des tests : le 1er décembre 2026 à 10 h. */
    private static final Clock HORLOGE = Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);
    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2026, 12, 1, 10, 0);

    @Mock
    private JetonDepot jetonDepot;

    private ServiceJetonReel service;
    private Utilisateur awa;

    @BeforeEach
    void preparer() {
        service = new ServiceJetonReel(jetonDepot, HORLOGE);
        awa = new Utilisateur("Kaboré", "Awa", "awa@exemple.com", Role.PARTICIPANT, StatutCompte.ACTIF);
    }

    // ---------- Création ----------

    @Test
    void leJetonFait32OctetsAleatoiresEtSeuleSonEmpreinteEstEnregistree() throws Exception {
        String valeur = service.creerJeton(awa, TypeJeton.ACTIVATION);

        assertThat(Base64.getUrlDecoder().decode(valeur)).hasSize(32);
        Jeton enregistre = jetonEnregistre();
        assertThat(enregistre.getValeurHachee())
                .hasSize(64)
                .isEqualTo(sha256(valeur))
                .isNotEqualTo(valeur);
        assertThat(enregistre.getUtilisateur()).isSameAs(awa);
        assertThat(enregistre.getType()).isEqualTo(TypeJeton.ACTIVATION);
        assertThat(enregistre.isUtilise()).isFalse();
    }

    @Test
    void deuxJetonsSontToujoursDifferents() {
        assertThat(service.creerJeton(awa, TypeJeton.ACTIVATION))
                .isNotEqualTo(service.creerJeton(awa, TypeJeton.ACTIVATION));
    }

    @ParameterizedTest
    @CsvSource({ "ACTIVATION, 72", "REINITIALISATION, 1", "RAFRAICHISSEMENT, 168" })
    void laDureeDependDuType(TypeJeton type, long heures) {
        service.creerJeton(awa, type);

        assertThat(jetonEnregistre().getDateExpiration()).isEqualTo(MAINTENANT.plusHours(heures));
    }

    // ---------- Consommation ----------

    @Test
    void unJetonValideEstMarqueUtiliseEtRenvoieLUtilisateur() throws Exception {
        Jeton jeton = jeton(TypeJeton.ACTIVATION, MAINTENANT.plusHours(1), false);
        when(jetonDepot.findByValeurHachee(sha256("abc"))).thenReturn(Optional.of(jeton));
        when(jetonDepot.marquerUtilise(5L)).thenReturn(1);

        Utilisateur utilisateur = service.consommerJeton("abc", TypeJeton.ACTIVATION);

        assertThat(utilisateur).isSameAs(awa);
        assertThat(jeton.isUtilise()).isTrue();
        verify(jetonDepot).marquerUtilise(5L);
    }

    @Test
    void unJetonInconnuDonne400() {
        when(jetonDepot.findByValeurHachee(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.consommerJeton("inconnu", TypeJeton.ACTIVATION))
                .isInstanceOf(RequeteInvalideException.class);
    }

    @Test
    void unJetonVideDonne400() {
        assertThatThrownBy(() -> service.consommerJeton(" ", TypeJeton.ACTIVATION))
                .isInstanceOf(RequeteInvalideException.class);
    }

    @Test
    void unJetonDUnAutreTypeDonne400() throws Exception {
        Jeton jeton = jeton(TypeJeton.REINITIALISATION, MAINTENANT.plusHours(1), false);
        when(jetonDepot.findByValeurHachee(sha256("abc"))).thenReturn(Optional.of(jeton));

        assertThatThrownBy(() -> service.consommerJeton("abc", TypeJeton.ACTIVATION))
                .isInstanceOf(RequeteInvalideException.class);
        verify(jetonDepot, never()).marquerUtilise(any());
    }

    @Test
    void unJetonExpireDonne410() throws Exception {
        Jeton jeton = jeton(TypeJeton.ACTIVATION, MAINTENANT.minusSeconds(1), false);
        when(jetonDepot.findByValeurHachee(sha256("abc"))).thenReturn(Optional.of(jeton));

        assertThatThrownBy(() -> service.consommerJeton("abc", TypeJeton.ACTIVATION))
                .isInstanceOf(LienExpireException.class);
        verify(jetonDepot, never()).marquerUtilise(any());
    }

    @Test
    void unJetonDejaUtiliseDonne410() throws Exception {
        Jeton jeton = jeton(TypeJeton.ACTIVATION, MAINTENANT.plusHours(1), true);
        when(jetonDepot.findByValeurHachee(sha256("abc"))).thenReturn(Optional.of(jeton));

        assertThatThrownBy(() -> service.consommerJeton("abc", TypeJeton.ACTIVATION))
                .isInstanceOf(LienExpireException.class);
    }

    @Test
    void unJetonUtiliseEnMemeTempsParUneAutreRequeteDonne410() throws Exception {
        Jeton jeton = jeton(TypeJeton.ACTIVATION, MAINTENANT.plusHours(1), false);
        when(jetonDepot.findByValeurHachee(sha256("abc"))).thenReturn(Optional.of(jeton));
        when(jetonDepot.marquerUtilise(5L)).thenReturn(0);

        assertThatThrownBy(() -> service.consommerJeton("abc", TypeJeton.ACTIVATION))
                .isInstanceOf(LienExpireException.class);
    }

    // ---------- Invalidation ----------

    @Test
    void invaliderMarqueUtilisesLesJetonsDuTypeEnUneRequete() {
        service.invaliderJetons(awa, TypeJeton.RAFRAICHISSEMENT);

        verify(jetonDepot).invaliderJetons(awa, TypeJeton.RAFRAICHISSEMENT);
    }

    private Jeton jetonEnregistre() {
        ArgumentCaptor<Jeton> capture = ArgumentCaptor.forClass(Jeton.class);
        verify(jetonDepot, atLeastOnce()).save(capture.capture());
        return capture.getValue();
    }

    private Jeton jeton(TypeJeton type, LocalDateTime expiration, boolean utilise) throws Exception {
        Jeton jeton = new Jeton(awa, type, sha256("abc"), expiration);
        jeton.setUtilise(utilise);
        ReflectionTestUtils.setField(jeton, "id", 5L);
        return jeton;
    }

    private static String sha256(String valeur) throws Exception {
        return HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(valeur.getBytes(StandardCharsets.UTF_8)));
    }
}
