package com.odc.backend.entite;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Mention d'un membre dans un commentaire (V12). */
@Entity
@Table(name = "mention_commentaire")
public class MentionCommentaire {

    @EmbeddedId
    private CommentaireUtilisateurId id;

    protected MentionCommentaire() {
        // constructeur exigé par JPA
    }

    public CommentaireUtilisateurId getId() {
        return id;
    }
}
