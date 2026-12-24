package com.odc.backend.entite;

import java.io.Serializable;
import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** Clé de lecture_conversation : une ligne par conversation et par personne. */
@Embeddable
public class LectureConversationId implements Serializable {

    @Column(name = "conversation_id")
    private Long conversationId;

    @Column(name = "utilisateur_id")
    private Long utilisateurId;

    protected LectureConversationId() {
        // constructeur exigé par JPA
    }

    public LectureConversationId(Long conversationId, Long utilisateurId) {
        this.conversationId = conversationId;
        this.utilisateurId = utilisateurId;
    }

    public Long getConversationId() {
        return conversationId;
    }

    public Long getUtilisateurId() {
        return utilisateurId;
    }

    @Override
    public boolean equals(Object autre) {
        return autre instanceof LectureConversationId cle
                && Objects.equals(conversationId, cle.conversationId)
                && Objects.equals(utilisateurId, cle.utilisateurId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(conversationId, utilisateurId);
    }
}
