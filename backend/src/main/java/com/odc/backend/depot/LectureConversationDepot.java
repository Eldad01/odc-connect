package com.odc.backend.depot;

import org.springframework.data.jpa.repository.JpaRepository;

import com.odc.backend.entite.LectureConversation;
import com.odc.backend.entite.LectureConversationId;

/** Accès à la table lecture_conversation : jusqu'où chacun a lu (V5). */
public interface LectureConversationDepot extends JpaRepository<LectureConversation, LectureConversationId> {
}
