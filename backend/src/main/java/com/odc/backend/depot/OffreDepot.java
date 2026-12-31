package com.odc.backend.depot;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.configuration.ConfigurationCacheOffres;
import com.odc.backend.entite.Offre;

/**
 * Accès à la table offre. Chacun y ajoute les requêtes dont il a besoin pour sa
 * partie.
 */
public interface OffreDepot extends JpaRepository<Offre, Long>, OffreDepotRequetes {

    /**
     * Passe au statut EXPIREE les offres actives dont la date limite est dépassée
     * (RG 06).
     */
    @CacheEvict(value = ConfigurationCacheOffres.CACHE_OFFRES, allEntries = true)
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE offre SET statut = 'EXPIREE', date_cloture = date_limite "
            + "WHERE statut = 'ACTIVE' AND date_limite < :maintenant", nativeQuery = true)
    int expirerOffresDepassees(@Param("maintenant") LocalDateTime maintenant);

    /** Détail d'une offre avec ses formations ciblées, en une seule requête. */
    @EntityGraph(attributePaths = "formations")
    @Query("select o from Offre o where o.id = :id")
    Optional<Offre> trouverAvecFormationsParId(@Param("id") Long id);

    /**
     * Ajoute ce nombre de consultations au compteur de l'offre en une seule
     * requête UPDATE, sans relire ni réenregistrer l'offre (section 4.1). Appelée
     * par lot par CompteurConsultations.
     */
    @Modifying
    @Query(value = "UPDATE offre SET nombre_consultations = nombre_consultations + :nombre WHERE id = :id",
            nativeQuery = true)
    int ajouterConsultations(@Param("id") Long id, @Param("nombre") Long nombre);
}