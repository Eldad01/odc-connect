package com.odc.backend.depot;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.odc.backend.entite.Attestation;

/**
 * Accès à la table attestation. Chacun y ajoute les requêtes dont il a besoin
 * pour sa partie.
 */
public interface AttestationDepot extends JpaRepository<Attestation, Long> {

    /** Attestation jointe a une periode (une seule par periode, RG 13). */
    Optional<Attestation> findByPeriodeId(Long periodeId);
}
