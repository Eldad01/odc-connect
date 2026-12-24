package com.odc.backend.entite;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * Ce qu'une personne a lu dans une conversation : le dernier message lu (V5).
 * Sert aux messages non lus et aux confirmations de lecture.
 */
@Entity
@Table(name = "lecture_conversation")
public class LectureConversation {

    @EmbeddedId
    private LectureConversationId id;

    @Column(name = "dernier_message_lu_id")
    private Long dernierMessageLuId;

    @Column(name = "date_lecture")
    private LocalDateTime dateLecture;

    protected LectureConversation() {
        // constructeur exigé par JPA
    }

    public LectureConversation(Long conversationId, Long utilisateurId) {
        this.id = new LectureConversationId(conversationId, utilisateurId);
    }

    /** Avance la lecture jusqu'à ce message ; ne revient jamais en arrière. */
    public void lireJusqua(Long messageId, LocalDateTime maintenant) {
        if (dernierMessageLuId == null || messageId > dernierMessageLuId) {
            dernierMessageLuId = messageId;
            dateLecture = maintenant;
        }
    }

    public LectureConversationId getId() {
        return id;
    }

    public Long getDernierMessageLuId() {
        return dernierMessageLuId;
    }

    public LocalDateTime getDateLecture() {
        return dateLecture;
    }
}
