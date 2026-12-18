package com.odc.backend.depot;

import org.springframework.data.jpa.repository.JpaRepository;

import com.odc.backend.entite.PeriodeParcours;

/**
 * Accès à la table periode_parcours. Chacun y ajoute les requêtes dont il a
 * besoin pour sa partie.
 */
public interface PeriodeParcoursDepot extends JpaRepository<PeriodeParcours, Long> {
}