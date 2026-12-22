package com.odc.backend.depot;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import com.odc.backend.entite.Candidature;
import com.odc.backend.entite.CandidatureId;

/**
 * Accès à la table candidature. Chacun y ajoute les requêtes dont il a besoin
 * pour sa partie.
 */
public interface CandidatureDepot extends JpaRepository<Candidature, CandidatureId> {

    /**
     * « Mes candidatures », la plus récente d'abord ; l'offre est chargée en même
     * temps.
     */
    @EntityGraph(attributePaths = "offre")
    Page<Candidature> findByParticipantIdOrderByDateCandidatureDesc(Long participantId, Pageable pageable);
}