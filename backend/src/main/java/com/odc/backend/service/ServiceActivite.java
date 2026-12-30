package com.odc.backend.service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.dto.DureeInactivite;
import com.odc.backend.dto.UniteInactivite;

/**
 * Statut « en ligne » de la messagerie. Après chaque requête authentifiée, la
 * dernière activité du compte est notée, au plus une fois par minute. Un
 * utilisateur est « en ligne » s'il a été actif il y a moins de 2 minutes.
 * <p>
 * L'heure de la dernière écriture de chaque compte (clé : son identifiant, lu
 * dans le jeton) est gardée en mémoire : dans la minute qui suit, aucune requête
 * n'est envoyée à la base. La condition de la requête SQL reste en place
 * (plusieurs instances de l'API restent correctes).
 */
@Service
public class ServiceActivite {

    /** Intervalle minimal entre deux écritures de la dernière activité. */
    static final Duration INTERVALLE_ECRITURE = Duration.ofMinutes(1);

    /** Durée pendant laquelle un utilisateur reste « en ligne » après sa dernière activité. */
    public static final Duration DUREE_EN_LIGNE = Duration.ofMinutes(2);

    /** Au-delà de ce nombre de comptes en mémoire, les écritures de plus d'une minute sont oubliées. */
    static final int TAILLE_MAX_MEMOIRE = 50_000;

    private final UtilisateurDepot utilisateurDepot;
    private final Clock horloge;

    /** Identifiant du compte -> heure de la dernière écriture enregistrée en base. */
    private final Map<Long, LocalDateTime> dernieresEcritures = new ConcurrentHashMap<>();

    public ServiceActivite(UtilisateurDepot utilisateurDepot, Clock horloge) {
        this.utilisateurDepot = utilisateurDepot;
        this.horloge = horloge;
    }

    /**
     * Note l'activité du compte de cette adresse ; la base n'écrit rien si elle a
     * déjà été notée il y a moins d'une minute.
     */
    public void enregistrer(String email) {
        enregistrer(email, null);
    }

    /**
     * Note l'activité du compte de cette adresse et de cet identifiant (lu dans le
     * jeton) : si une écriture a été faite il y a moins d'une minute, rien n'est
     * demandé à la base. Sans identifiant, la base décide seule (condition SQL).
     */
    public void enregistrer(String email, Long utilisateurId) {
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        LocalDateTime seuil = maintenant.minus(INTERVALLE_ECRITURE);
        if (utilisateurId != null) {
            LocalDateTime derniere = dernieresEcritures.get(utilisateurId);
            if (derniere != null && derniere.isAfter(seuil)) {
                return;
            }
        }
        utilisateurDepot.enregistrerActivite(email, maintenant, seuil);
        if (utilisateurId != null) {
            retenir(utilisateurId, maintenant);
        }
    }

    /**
     * Retient l'heure de l'écriture une fois qu'elle est validée en base : si la
     * transaction en cours est annulée, rien n'est retenu.
     */
    private void retenir(Long cle, LocalDateTime moment) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    memoriser(cle, moment);
                }
            });
        } else {
            memoriser(cle, moment);
        }
    }

    private void memoriser(Long cle, LocalDateTime moment) {
        if (dernieresEcritures.size() >= TAILLE_MAX_MEMOIRE) {
            LocalDateTime seuil = LocalDateTime.now(horloge).minus(INTERVALLE_ECRITURE);
            dernieresEcritures.values().removeIf(derniere -> !derniere.isAfter(seuil));
        }
        dernieresEcritures.put(cle, moment);
    }

    /** Heure avant laquelle une activité ne compte plus comme « en ligne ». */
    public LocalDateTime seuilEnLigne() {
        return LocalDateTime.now(horloge).minus(DUREE_EN_LIGNE);
    }

    /** Vrai si la dernière activité date de moins de 2 minutes. */
    public boolean estEnLigne(LocalDateTime derniereActivite) {
        return derniereActivite != null && derniereActivite.isAfter(seuilEnLigne());
    }

    /**
     * Depuis combien de temps le membre est inactif, arrondi vers le bas : en
     * minutes sous 1 heure, en heures sous 24 heures, en jours au-delà. Null s'il
     * est en ligne ou n'a jamais été actif. La date exacte n'est jamais renvoyée.
     */
    public DureeInactivite inactifDepuis(LocalDateTime derniereActivite) {
        if (derniereActivite == null || estEnLigne(derniereActivite)) {
            return null;
        }
        Duration ecoule = Duration.between(derniereActivite, LocalDateTime.now(horloge));
        if (ecoule.compareTo(Duration.ofHours(1)) < 0) {
            return new DureeInactivite(ecoule.toMinutes(), UniteInactivite.MINUTES);
        }
        if (ecoule.compareTo(Duration.ofDays(1)) < 0) {
            return new DureeInactivite(ecoule.toHours(), UniteInactivite.HEURES);
        }
        return new DureeInactivite(ecoule.toDays(), UniteInactivite.JOURS);
    }
}
