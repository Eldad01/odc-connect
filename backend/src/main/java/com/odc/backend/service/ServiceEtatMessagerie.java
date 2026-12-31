package com.odc.backend.service;

import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.odc.backend.depot.ConversationDepot;
import com.odc.backend.depot.NotificationDepot;
import com.odc.backend.dto.EtatMessagerieReponse;
import com.odc.backend.entite.Utilisateur;
import com.odc.backend.service.VersionsMessagerie.ProfilMessagerie;

/**
 * Interrogations répétées de la messagerie (badges toutes les 30 s, nouveaux
 * messages toutes les 5 s) : quand rien n'a changé, l'ETag est calculé en
 * mémoire et la réponse 304 ne fait aucune requête à la base.
 */
@Service
public class ServiceEtatMessagerie {

    private final VersionsMessagerie versions;
    private final ConversationDepot conversationDepot;
    private final NotificationDepot notificationDepot;
    /** app.messagerie.groupes-actives : faux = les groupes ne comptent pas dans les non-lus (lot 13). */
    private final boolean groupesActives;

    public ServiceEtatMessagerie(VersionsMessagerie versions, ConversationDepot conversationDepot,
            NotificationDepot notificationDepot,
            @Value("${app.messagerie.groupes-actives:false}") boolean groupesActives) {
        this.groupesActives = groupesActives;
        this.versions = versions;
        this.conversationDepot = conversationDepot;
        this.notificationDepot = notificationDepot;
    }

    /**
     * ETag actuel de l'état de cet utilisateur, calculé en mémoire ; vide si son
     * compte n'est pas actif (la requête suit alors le chemin normal, qui répond 403).
     */
    public Optional<String> etagEtat(Long utilisateurId) {
        ProfilMessagerie profil = versions.profil(utilisateurId);
        return profil.actif() ? Optional.of(versions.etagEtat(utilisateurId, profil)) : Optional.empty();
    }

    /**
     * État complet : la version est calculée AVANT les comptages, pour qu'un
     * changement arrivé entre-temps donne toujours une nouvelle version ensuite.
     */
    @Transactional(readOnly = true)
    public EtatMessagerieReponse etat(Utilisateur moi) {
        String version = versions.etagEtat(moi.getId(), versions.profil(moi.getId()));
        return new EtatMessagerieReponse(version, conversationDepot.nombreNonLus(moi.getId(), groupesActives),
                notificationDepot.countByParticipantIdAndLueFalse(moi.getId()));
    }

    /**
     * ETag actuel des nouveaux messages (paramètre apres) de cette conversation,
     * calculé en mémoire ; vide si le compte n'est pas actif ou si la
     * conversation ne lui est pas accessible (chemin normal : 403 ou 404).
     */
    public Optional<String> etagNouveauxMessages(Long utilisateurId, Long conversationId, Long apres) {
        ProfilMessagerie profil = versions.profil(utilisateurId);
        if (!profil.actif() || !profil.conversations().contains(conversationId)) {
            return Optional.empty();
        }
        return Optional.of(versions.etagMessages(utilisateurId, conversationId, apres));
    }

    /**
     * ETag des nouveaux messages, à calculer AVANT de lire les messages. Charge
     * aussi son profil de messagerie, pour que les interrogations suivantes
     * soient vérifiées en mémoire.
     */
    public String etagMessages(Long utilisateurId, Long conversationId, Long apres) {
        versions.profil(utilisateurId);
        return versions.etagMessages(utilisateurId, conversationId, apres);
    }
}
