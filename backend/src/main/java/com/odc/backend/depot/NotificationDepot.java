package com.odc.backend.depot;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.Notification;
import com.odc.backend.entite.TypeNotification;

/**
 * Accès à la table notification. Chacun y ajoute les requêtes dont il a besoin
 * pour sa partie.
 */
public interface NotificationDepot extends JpaRepository<Notification, Long> {

    /**
     * Historique d'un participant, la plus récente d'abord ; l'offre est chargée en
     * même temps.
     */
    @EntityGraph(attributePaths = "offre")
    Page<Notification> findByParticipantIdOrderByDateEnvoiDesc(Long participantId, Pageable pageable);

    /**
     * Historique « Mes notifications » (US 05) limité aux types donnés : les
     * notifications d'offres, pour que /moi/notifications reste inchangé.
     */
    @EntityGraph(attributePaths = "offre")
    Page<Notification> findByParticipantIdAndTypeInOrderByDateEnvoiDesc(Long participantId,
            Collection<TypeNotification> types, Pageable pageable);

    /** Toutes les notifications d'un utilisateur, la plus récente d'abord. */
    @EntityGraph(attributePaths = {"offre", "utilisateurLie", "groupe", "publication", "commentaire", "evenement",
            "demandeAdhesion"})
    Page<Notification> findByParticipantIdOrderByDateEnvoiDescIdDesc(Long utilisateurId, Pageable pageable);

    /** Les notifications non lues d'un utilisateur, la plus récente d'abord. */
    @EntityGraph(attributePaths = {"offre", "utilisateurLie", "groupe", "publication", "commentaire", "evenement",
            "demandeAdhesion"})
    Page<Notification> findByParticipantIdAndLueFalseOrderByDateEnvoiDescIdDesc(Long utilisateurId,
            Pageable pageable);

    long countByParticipantIdAndLueFalse(Long utilisateurId);

    /** Ses notifications de ces types (filtre par catégorie), les non lues seulement si demandé. */
    @EntityGraph(attributePaths = {"offre", "utilisateurLie", "groupe", "publication", "commentaire", "evenement",
            "demandeAdhesion"})
    @Query(value = """
            select n from Notification n
            where n.participant.id = :utilisateurId and n.type in :types and (:nonLues = false or n.lue = false)
            order by n.dateEnvoi desc, n.id desc
            """, countQuery = """
            select count(n) from Notification n
            where n.participant.id = :utilisateurId and n.type in :types and (:nonLues = false or n.lue = false)
            """)
    Page<Notification> parTypes(@Param("utilisateurId") Long utilisateurId,
            @Param("types") Collection<TypeNotification> types, @Param("nonLues") boolean nonLues,
            Pageable pageable);

    /** Une notification seulement si elle appartient à cet utilisateur. */
    @EntityGraph(attributePaths = {"offre", "utilisateurLie"})
    Optional<Notification> findByIdAndParticipantId(Long id, Long utilisateurId);

    /** Marque lues toutes les notifications non lues d'un utilisateur. */
    @Modifying(flushAutomatically = true)
    @Query("update Notification n set n.lue = true where n.participant.id = :utilisateurId and n.lue = false")
    int marquerToutesLues(@Param("utilisateurId") Long utilisateurId);

    /**
     * Paires [participantId, offreId] des rappels à envoyer (US 05, US 08, RG 08,
     * RG 11) : offres actives
     * dont la date limite tombe entre maintenant et la limite, pour les
     * participants actifs qui ont une
     * période validée dans une formation ciblée OU l'offre en favori, rappels non
     * coupés, pas encore rappelés.
     */
    @Query(value = """
            SELECT DISTINCT u.id AS participant_id, o.id AS offre_id
            FROM offre o
            JOIN utilisateur u ON u.role = 'PARTICIPANT' AND u.statut = 'ACTIF'
            WHERE o.statut = 'ACTIVE'
              AND o.date_limite > :maintenant AND o.date_limite <= :limite
              AND (EXISTS (SELECT 1 FROM parcours p
                           JOIN periode_parcours pp ON pp.parcours_id = p.id AND pp.verification = 'VALIDE'
                           JOIN offre_formation ofo ON ofo.formation_id = p.formation_id
                           WHERE p.participant_id = u.id AND ofo.offre_id = o.id)
                   OR EXISTS (SELECT 1 FROM favori f WHERE f.participant_id = u.id AND f.offre_id = o.id))
              AND NOT EXISTS (SELECT 1 FROM parametres_notification pn
                              WHERE pn.participant_id = u.id AND pn.rappels_actifs = FALSE)
              AND NOT EXISTS (SELECT 1 FROM notification n
                              WHERE n.participant_id = u.id AND n.offre_id = o.id AND n.type = 'RAPPEL')
            """, nativeQuery = true)
    List<Object[]> trouverRappelsAEnvoyer(@Param("maintenant") LocalDateTime maintenant,
            @Param("limite") LocalDateTime limite);

    /** La notification NOUVEAU_MESSAGE non lue de ce destinataire pour cette conversation, s'il y en a une. */
    Optional<Notification> findFirstByParticipantIdAndConversationIdAndTypeAndLueFalse(Long utilisateurId,
            Long conversationId, TypeNotification type);

    /** Marque lues les notifications de cette conversation pour cet utilisateur. */
    @Modifying(flushAutomatically = true)
    @Query("""
            update Notification n set n.lue = true
            where n.participant.id = :utilisateurId and n.conversation.id = :conversationId and n.lue = false
            """)
    int marquerConversationLue(@Param("utilisateurId") Long utilisateurId,
            @Param("conversationId") Long conversationId);

    /** Marque lues toutes ses notifications de messagerie (« tout marquer comme lu », lot 14). */
    @Modifying(flushAutomatically = true)
    @Query("""
            update Notification n set n.lue = true
            where n.participant.id = :utilisateurId and n.conversation is not null and n.lue = false
            """)
    int marquerConversationsLues(@Param("utilisateurId") Long utilisateurId);
}
