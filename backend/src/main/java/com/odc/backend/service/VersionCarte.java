package com.odc.backend.service;

import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Version de la carte des membres, gardée en mémoire, pour répondre « rien de
 * nouveau » (304) à GET /positions sans aucune requête à la base.
 * <p>
 * La version augmente, après la validation de la transaction, quand quelque
 * chose peut changer ce qu'un membre voit sur la carte :
 * <ul>
 * <li>un partage activé, désactivé ou réglé (visibilité, destinataires), un
 * niveau de précision changé, un point arrondi qui change (ServicePositions) ;</li>
 * <li>un compte modifié (statut, ville, pays…), une conversation privée créée
 * (les contacts), une demande de contact, un membre de groupe ajouté, retiré ou
 * changé de rôle, une formation validée ou retirée ({@link EcouteurVersionCarte}).</li>
 * </ul>
 * L'ETag contient aussi la minute en cours : « en ligne » et « depuis » peuvent
 * donc avoir jusqu'à une minute de retard (la dernière activité est écrite par une
 * requête groupée, qui ne change pas la version). Il contient l'identifiant de
 * l'utilisateur et un identifiant d'instance tiré au démarrage : un ETag d'un
 * autre utilisateur ou d'avant un redémarrage n'est jamais reconnu.
 * <p>
 * Limite : cette version est propre à une instance de l'API. Avec plusieurs
 * instances, il faudrait un stockage partagé (par exemple Redis).
 */
@Service
public class VersionCarte {

    private final String instance = Long.toString(System.currentTimeMillis(), 36)
            + Integer.toString(ThreadLocalRandom.current().nextInt(36 * 36), 36);
    private final AtomicLong version = new AtomicLong(1);
    private final Clock horloge;

    public VersionCarte(Clock horloge) {
        this.horloge = horloge;
    }

    /**
     * ETag de GET /positions pour cet utilisateur et cette requête (filtres et page).
     * Calculé AVANT de lire la base : au pire une réponse 200 de plus, jamais un 304 à tort.
     */
    public String etag(Long utilisateurId, String requete) {
        long minute = Instant.now(horloge).getEpochSecond() / 60;
        return instance + "-" + version.get() + "-" + minute + "-" + utilisateurId + "-" + requete;
    }

    /** Quelque chose a changé pour la carte : la version augmente après la validation. */
    public void modifiee() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    modifieeMaintenant();
                }
            });
        } else {
            modifieeMaintenant();
        }
    }

    /** Changement déjà validé (appelé après la validation). */
    void modifieeMaintenant() {
        version.incrementAndGet();
    }
}
