package com.odc.backend.depot;

import org.springframework.data.jpa.repository.JpaRepository;

import com.odc.backend.entite.PartagePosition;

/**
 * Accès à la table partage_position ; pas de ligne = mode fantôme (V5). Les
 * lectures de la carte sont dans {@link CarteDepot} (lot 12). Depuis le lot 12,
 * un partage n'expire plus (date_fin reste vide) : la tâche qui supprimait les
 * partages expirés a été retirée au lot 13.
 */
public interface PartagePositionDepot extends JpaRepository<PartagePosition, Long> {
}
