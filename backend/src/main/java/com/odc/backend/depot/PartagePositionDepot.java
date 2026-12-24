package com.odc.backend.depot;

import org.springframework.data.jpa.repository.JpaRepository;

import com.odc.backend.entite.PartagePosition;

/** Accès à la table partage_position ; pas de ligne = mode fantôme (V5). */
public interface PartagePositionDepot extends JpaRepository<PartagePosition, Long> {
}
