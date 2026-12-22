package com.odc.backend.depot;

import org.springframework.data.jpa.repository.JpaRepository;

import com.odc.backend.entite.Parcours;

/**
 * Accès à la table parcours. Chacun y ajoute les requêtes dont il a besoin pour
 * sa partie.
 */
public interface ParcoursDepot extends JpaRepository<Parcours, Long> {

    /** Vrai si ce participant a déjà un parcours dans cette formation (RG 17). */
    boolean existsByParticipantIdAndFormationId(Long participantId, Long formationId);
}
