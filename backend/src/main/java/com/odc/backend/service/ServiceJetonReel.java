package com.odc.backend.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.JetonDepot;
import com.odc.backend.entite.Jeton;
import com.odc.backend.entite.TypeJeton;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.exception.LienExpireException;
import com.odc.backend.exception.RequeteInvalideException;

/**
 * Version réelle de ServiceJeton (CDCT, section 5.3) : jetons à usage unique
 * pour l'activation, la réinitialisation du mot de passe et le renouvellement
 * de la session.
 * <ul>
 * <li>Le jeton est un nombre aléatoire de 32 octets (SecureRandom), écrit en Base64 URL.</li>
 * <li>Seule son empreinte SHA-256 est enregistrée : la base ne contient jamais le jeton lui-même.</li>
 * <li>Durée : 72 heures (ACTIVATION), 1 heure (REINITIALISATION), 7 jours (RAFRAICHISSEMENT).</li>
 * </ul>
 */
@Service
public class ServiceJetonReel implements ServiceJeton {

    private static final int TAILLE_OCTETS = 32;

    private final JetonDepot jetonDepot;
    private final Clock horloge;
    private final SecureRandom aleatoire = new SecureRandom();

    public ServiceJetonReel(JetonDepot jetonDepot, Clock horloge) {
        this.jetonDepot = jetonDepot;
        this.horloge = horloge;
    }

    @Override
    @Transactional
    public String creerJeton(Utilisateur utilisateur, TypeJeton type) {
        byte[] octets = new byte[TAILLE_OCTETS];
        aleatoire.nextBytes(octets);
        String valeur = Base64.getUrlEncoder().withoutPadding().encodeToString(octets);

        LocalDateTime expiration = LocalDateTime.now(horloge).plus(duree(type));
        jetonDepot.save(new Jeton(utilisateur, type, empreinte(valeur), expiration));
        return valeur;
    }

    @Override
    @Transactional
    public Utilisateur consommerJeton(String valeur, TypeJeton type) {
        if (valeur == null || valeur.isBlank()) {
            throw new RequeteInvalideException("Ce lien n'est pas valide.");
        }
        Jeton jeton = jetonDepot.findByValeurHachee(empreinte(valeur))
                .filter(j -> j.getType() == type)
                .orElseThrow(() -> new RequeteInvalideException("Ce lien n'est pas valide."));

        boolean expire = !jeton.getDateExpiration().isAfter(LocalDateTime.now(horloge));
        if (jeton.isUtilise() || expire) {
            throw new LienExpireException("Ce lien a expiré ou a déjà été utilisé. Demandez un nouveau lien.");
        }
        // Mise à jour conditionnelle : si deux requêtes arrivent en même temps, une seule réussit.
        if (jetonDepot.marquerUtilise(jeton.getId()) == 0) {
            throw new LienExpireException("Ce lien a expiré ou a déjà été utilisé. Demandez un nouveau lien.");
        }
        jeton.setUtilise(true);
        return jeton.getUtilisateur();
    }

    @Override
    @Transactional
    public void invaliderJetons(Utilisateur utilisateur, TypeJeton type) {
        jetonDepot.invaliderJetons(utilisateur, type);
    }

    /** Durée de validité selon le type de jeton (section 4.2). */
    static Duration duree(TypeJeton type) {
        return switch (type) {
            case ACTIVATION -> Duration.ofHours(72);
            case REINITIALISATION -> Duration.ofHours(1);
            case RAFRAICHISSEMENT -> Duration.ofDays(7);
        };
    }

    /** Empreinte SHA-256 du jeton, en 64 caractères hexadécimaux (colonne valeur_hachee). */
    static String empreinte(String valeur) {
        try {
            byte[] hache = MessageDigest.getInstance("SHA-256").digest(valeur.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hache);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponible", e);
        }
    }
}
