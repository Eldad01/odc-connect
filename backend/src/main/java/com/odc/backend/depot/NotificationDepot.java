package com.odc.backend.depot;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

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
}