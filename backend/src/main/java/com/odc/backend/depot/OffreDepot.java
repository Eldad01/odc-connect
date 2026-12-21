package com.odc.backend.depot;

import java.time.LocalDateTime;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.Offre;

/**
 * Accès à la table offre. Chacun y ajoute les requêtes dont il a besoin pour sa
 * partie.
 */
public interface OffreDepot extends JpaRepository<Offre, Long> {

    /**
     * Passe au statut EXPIREE les offres actives dont la date limite est dépassée
     * (RG 06).
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE offre SET statut = 'EXPIREE' WHERE statut = 'ACTIVE' AND date_limite < :maintenant", nativeQuery = true)
    int expirerOffresDepassees(@Param("maintenant") LocalDateTime maintenant);
}