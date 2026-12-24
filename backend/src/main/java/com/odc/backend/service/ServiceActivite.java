package com.odc.backend.service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.UtilisateurDepot;

/**
 * Statut « en ligne » de la messagerie. Après chaque requête authentifiée, la
 * dernière activité du compte est notée, au plus une fois par minute. Un
 * utilisateur est « en ligne » s'il a été actif il y a moins de 2 minutes.
 */
@Service
public class ServiceActivite {

    /** Intervalle minimal entre deux écritures de la dernière activité. */
    static final Duration INTERVALLE_ECRITURE = Duration.ofMinutes(1);

    /** Durée pendant laquelle un utilisateur reste « en ligne » après sa dernière activité. */
    public static final Duration DUREE_EN_LIGNE = Duration.ofMinutes(2);

    private final UtilisateurDepot utilisateurDepot;
    private final Clock horloge;

    public ServiceActivite(UtilisateurDepot utilisateurDepot, Clock horloge) {
        this.utilisateurDepot = utilisateurDepot;
        this.horloge = horloge;
    }

    /**
     * Note l'activité du compte de cette adresse ; rien n'est écrit si elle a
     * déjà été notée il y a moins d'une minute.
     */
    @Transactional
    public void enregistrer(String email) {
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        utilisateurDepot.enregistrerActivite(email, maintenant, maintenant.minus(INTERVALLE_ECRITURE));
    }

    /** Heure avant laquelle une activité ne compte plus comme « en ligne ». */
    public LocalDateTime seuilEnLigne() {
        return LocalDateTime.now(horloge).minus(DUREE_EN_LIGNE);
    }

    /** Vrai si la dernière activité date de moins de 2 minutes. */
    public boolean estEnLigne(LocalDateTime derniereActivite) {
        return derniereActivite != null && derniereActivite.isAfter(seuilEnLigne());
    }
}
