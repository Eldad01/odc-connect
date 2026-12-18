package com.odc.backend.depot;

import org.springframework.data.jpa.repository.JpaRepository;

import com.odc.backend.entite.Candidature;
import com.odc.backend.entite.CandidatureId;

/**
 * Accès à la table candidature. Chacun y ajoute les requêtes dont il a besoin
 * pour sa partie.
 */
public interface CandidatureDepot extends JpaRepository<Candidature, CandidatureId> {
}