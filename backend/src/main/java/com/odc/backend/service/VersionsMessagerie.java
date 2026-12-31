package com.odc.backend.service;

import java.time.Duration;
import java.util.Collection;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.odc.backend.depot.ConversationDepot;
import com.odc.backend.depot.UtilisateurDepot;
import com.odc.backend.entite.StatutCompte;

/**
 * Versions de la messagerie, gardées en mémoire, pour répondre « rien de
 * nouveau » (304) sans aucune requête à la base.
 * <p>
 * Chaque utilisateur et chaque conversation ont une version. Toutes les
 * versions viennent d'un même compteur qui ne fait qu'augmenter : un
 * changement donne toujours une version plus grande que toutes les autres.
 * La version de l'état d'un utilisateur est donc la plus grande parmi : sa
 * version, celles de toutes ses conversations (privées et groupes) et la
 * version générale.
 * <ul>
 * <li>Utilisateur : notification créée ou lue, appartenance changée.</li>
 * <li>Conversation : message envoyé, modifié ou supprimé, lecture enregistrée.</li>
 * <li>Générale : changement qui touche tout le monde (formation, période, offre supprimée).</li>
 * </ul>
 * Une version absente (jamais vue, ou sortie du cache) est créée avec une
 * nouvelle valeur du compteur : au pire une réponse 200 de plus, jamais un
 * 304 à tort. L'« époque » (tirée au démarrage) fait qu'une version d'avant
 * un redémarrage n'est jamais reconnue.
 * <p>
 * Le profil de messagerie de chaque utilisateur (compte actif, conversations
 * accessibles) est gardé 60 secondes au plus, et effacé dès que son
 * appartenance change. Les changements sont pris en compte après la
 * validation de la transaction, jamais avant.
 * <p>
 * Limite : ces versions sont propres à une instance de l'API. Avec plusieurs
 * instances, il faudrait un stockage partagé (par exemple Redis).
 */
@Service
public class VersionsMessagerie {

    /** Durée de vie maximale du profil de messagerie d'un utilisateur. */
    public static final Duration DUREE_PROFIL = Duration.ofSeconds(60);

    /** Profil de messagerie d'un utilisateur : compte actif, conversations accessibles. */
    public record ProfilMessagerie(boolean actif, Set<Long> conversations) {
    }

    private final ConversationDepot conversationDepot;
    private final UtilisateurDepot utilisateurDepot;
    /** app.messagerie.groupes-actives : faux = les groupes ne font pas partie du profil (lot 13). */
    private final boolean groupesActives;

    private final String epoque = Long.toString(System.currentTimeMillis(), 36)
            + Integer.toString(ThreadLocalRandom.current().nextInt(36 * 36), 36);
    private final AtomicLong compteur = new AtomicLong();
    private final AtomicLong versionGenerale = new AtomicLong(compteur.incrementAndGet());
    private final Cache<Long, Long> versionsUtilisateurs = Caffeine.newBuilder()
            .maximumSize(200_000).expireAfterAccess(Duration.ofHours(2)).build();
    private final Cache<Long, Long> versionsConversations = Caffeine.newBuilder()
            .maximumSize(500_000).expireAfterAccess(Duration.ofHours(2)).build();
    private final Cache<Long, ProfilMessagerie> profils = Caffeine.newBuilder()
            .maximumSize(100_000).expireAfterWrite(DUREE_PROFIL).build();

    public VersionsMessagerie(ConversationDepot conversationDepot, UtilisateurDepot utilisateurDepot,
            @Value("${app.messagerie.groupes-actives:false}") boolean groupesActives) {
        this.conversationDepot = conversationDepot;
        this.groupesActives = groupesActives;
        this.utilisateurDepot = utilisateurDepot;
    }

    // ---- Lecture ------------------------------------------------------------------------

    /**
     * Profil de messagerie de l'utilisateur, lu en mémoire ; chargé depuis la
     * base (deux requêtes) s'il est absent ou a plus de 60 secondes.
     */
    public ProfilMessagerie profil(Long utilisateurId) {
        return profils.get(utilisateurId, id -> new ProfilMessagerie(
                utilisateurDepot.statutDe(id).map(statut -> statut == StatutCompte.ACTIF).orElse(false),
                Set.copyOf(conversationDepot.tousIdsAccessibles(id, groupesActives))));
    }

    /** ETag de l'état de la messagerie (badges) de cet utilisateur. */
    public String etagEtat(Long utilisateurId, ProfilMessagerie profil) {
        long version = Math.max(versionGenerale.get(), version(versionsUtilisateurs, utilisateurId));
        for (Long conversationId : profil.conversations()) {
            version = Math.max(version, version(versionsConversations, conversationId));
        }
        return epoque + "-" + version;
    }

    /** ETag des nouveaux messages d'une conversation, pour cet utilisateur et ce paramètre « apres ». */
    public String etagMessages(Long utilisateurId, Long conversationId, Long apres) {
        long version = Math.max(versionGenerale.get(), version(versionsConversations, conversationId));
        return epoque + "-" + version + "-" + utilisateurId + "-" + apres;
    }

    // ---- Changements, pris en compte après la validation de la transaction en cours -----

    /** Quelque chose a changé dans ces conversations (lecture, réglages de lecture). */
    public void conversationsModifiees(Collection<Long> conversationIds) {
        Set<Long> ids = Set.copyOf(conversationIds);
        apresValidation(() -> ids.forEach(this::conversationModifieeMaintenant));
    }

    /** Les notifications de ces utilisateurs ont changé (insertion groupée en SQL). */
    public void utilisateursModifies(Collection<Long> utilisateurIds) {
        Set<Long> ids = Set.copyOf(utilisateurIds);
        apresValidation(() -> ids.forEach(this::utilisateurModifieMaintenant));
    }

    /** Ses notifications ont changé (par exemple toutes marquées lues). */
    public void utilisateurModifie(Long utilisateurId) {
        apresValidation(() -> utilisateurModifieMaintenant(utilisateurId));
    }

    // ---- Changements déjà validés (appelés après la validation) --------------------------

    void conversationModifieeMaintenant(Long conversationId) {
        versionsConversations.put(conversationId, compteur.incrementAndGet());
    }

    void utilisateurModifieMaintenant(Long utilisateurId) {
        versionsUtilisateurs.put(utilisateurId, compteur.incrementAndGet());
    }

    /** Son compte ou ses conversations ont changé : profil effacé, version augmentée. */
    void appartenanceModifieeMaintenant(Long utilisateurId) {
        profils.invalidate(utilisateurId);
        utilisateurModifieMaintenant(utilisateurId);
    }

    /** Changement qui peut toucher tout le monde : tous les profils effacés, version générale augmentée. */
    void changementGeneralMaintenant() {
        profils.invalidateAll();
        versionGenerale.set(compteur.incrementAndGet());
    }

    private long version(Cache<Long, Long> versions, Long id) {
        return versions.get(id, absent -> compteur.incrementAndGet());
    }

    /** Exécute l'action après la validation de la transaction en cours, ou tout de suite s'il n'y en a pas. */
    private static void apresValidation(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }
}
