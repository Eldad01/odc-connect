package com.odc.backend.depot;

import org.springframework.data.jpa.repository.JpaRepository;

import com.odc.backend.entite.Message;

/** Accès à la table message (messagerie, V5). */
public interface MessageDepot extends JpaRepository<Message, Long> {
}
