package com.odc.backend.depot;

import org.springframework.data.jpa.repository.JpaRepository;

import com.odc.backend.entite.Conversation;

/** Accès à la table conversation (messagerie, V5). */
public interface ConversationDepot extends JpaRepository<Conversation, Long> {
}
