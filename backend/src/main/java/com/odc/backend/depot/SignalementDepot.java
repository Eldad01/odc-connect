package com.odc.backend.depot;

import org.springframework.data.jpa.repository.JpaRepository;

import com.odc.backend.entite.Signalement;

/** Accès à la table signalement (V5). */
public interface SignalementDepot extends JpaRepository<Signalement, Long> {
}
