package com.odc.backend.depot;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.Notification;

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
}