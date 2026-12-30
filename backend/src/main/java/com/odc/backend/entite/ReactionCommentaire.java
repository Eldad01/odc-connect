package com.odc.backend.entite;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** « J'aime » d'un membre sur un commentaire (V12). */
@Entity
@Table(name = "reaction_commentaire")
public class ReactionCommentaire {

    @EmbeddedId
    private CommentaireUtilisateurId id;

    protected ReactionCommentaire() {
        // constructeur exigé par JPA
    }

    public CommentaireUtilisateurId getId() {
        return id;
    }
}
