package com.odc.backend.depot;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.Jeton;

/**
 * Accès à la table jeton. Chacun y ajoute les requêtes dont il a besoin pour sa
 * partie.
 */
public interface JetonDepot extends JpaRepository<Jeton, Long> {

    Optional<Jeton> findByValeurHachee(String valeurHachee);

    /**
     * Supprime les jetons déjà utilisés ou expirés (nettoyage quotidien, section
     * 3.6).
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "DELETE FROM jeton WHERE utilise = TRUE OR date_expiration < :maintenant", nativeQuery = true)
    int supprimerJetonsInutilisables(@Param("maintenant") LocalDateTime maintenant);
}