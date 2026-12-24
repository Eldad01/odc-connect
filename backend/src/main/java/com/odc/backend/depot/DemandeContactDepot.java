package com.odc.backend.depot;

import org.springframework.data.jpa.repository.JpaRepository;

import com.odc.backend.entite.DemandeContact;

/** Accès à la table demande_contact (V5). */
public interface DemandeContactDepot extends JpaRepository<DemandeContact, Long> {
}
