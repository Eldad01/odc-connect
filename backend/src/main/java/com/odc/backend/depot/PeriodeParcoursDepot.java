package com.odc.backend.depot;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.PeriodeParcours;
import com.odc.backend.entite.StatutVerification;

/**
 * Accès à la table periode_parcours. Chacun y ajoute les requêtes dont il a
 * besoin pour sa partie.
 */
public interface PeriodeParcoursDepot extends JpaRepository<PeriodeParcours, Long> {

    /**
     * Une periode avec son parcours, son participant et sa formation deja
     * charges, pour verifier le proprietaire et le chevauchement des dates.
     */
    @Query("""
            select pp from PeriodeParcours pp
            join fetch pp.parcours p
            join fetch p.participant
            join fetch p.formation
            where pp.id = :id
            """)
    Optional<PeriodeParcours> findByIdAvecParcours(@Param("id") Long id);

    /** Periodes de plusieurs parcours en une seule requete (profil, US 10). */
    @Query("""
            select pp from PeriodeParcours pp
            where pp.parcours.id in :parcoursIds
            order by pp.dateDeclaration asc, pp.id asc
            """)
    List<PeriodeParcours> findAllByParcoursIds(@Param("parcoursIds") Collection<Long> parcoursIds);

    /**
     * Periodes a verifier par l'administrateur, avec leur parcours, leur
     * participant et leur formation deja charges (US 10, tache 5). Les plus
     * anciennes declarations d'abord.
     */
    @Query(value = """
            select pp from PeriodeParcours pp
            join fetch pp.parcours p
            join fetch p.participant
            join fetch p.formation
            where pp.verification = :verification
            order by pp.dateDeclaration asc, pp.id asc
            """, countQuery = """
            select count(pp) from PeriodeParcours pp
            where pp.verification = :verification
            """)
    Page<PeriodeParcours> trouverPourVerification(@Param("verification") StatutVerification verification,
            Pageable pageable);

    /** Toutes les periodes, sans filtre de verification (US 10, tache 5). */
    @Query(value = """
            select pp from PeriodeParcours pp
            join fetch pp.parcours p
            join fetch p.participant
            join fetch p.formation
            order by pp.dateDeclaration asc, pp.id asc
            """, countQuery = "select count(pp) from PeriodeParcours pp")
    Page<PeriodeParcours> trouverToutesPourVerification(Pageable pageable);

    /**
     * Periodes d'un statut donne pour plusieurs parcours, en une seule requete
     * (historique des periodes deja validees, US 10, tache 5).
     */
    @Query("""
            select pp from PeriodeParcours pp
            join fetch pp.parcours
            where pp.parcours.id in :parcoursIds
              and pp.verification = :verification
            order by pp.dateDeclaration asc, pp.id asc
            """)
    List<PeriodeParcours> findAllByParcoursIdsAndVerification(
            @Param("parcoursIds") Collection<Long> parcoursIds,
            @Param("verification") StatutVerification verification);
}
