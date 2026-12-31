package com.odc.backend.depot;

import java.time.LocalDateTime;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.PartagePosition;

/**
 * Accès à la table partage_position ; pas de ligne = mode fantôme (V5). Les
 * lectures de la carte sont dans {@link CarteDepot} (lot 12).
 */
public interface PartagePositionDepot extends JpaRepository<PartagePosition, Long> {

    /** Supprime les partages expirés (leurs destinataires partent avec, par ON DELETE CASCADE). */
    @Modifying
    @Query(value = "DELETE FROM partage_position WHERE date_fin IS NOT NULL AND date_fin <= :maintenant",
            nativeQuery = true)
    int supprimerExpires(@Param("maintenant") LocalDateTime maintenant);
}
