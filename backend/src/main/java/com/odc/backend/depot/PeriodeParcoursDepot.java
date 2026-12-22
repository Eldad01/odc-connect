package com.odc.backend.depot;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.odc.backend.entite.PeriodeParcours;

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
}
