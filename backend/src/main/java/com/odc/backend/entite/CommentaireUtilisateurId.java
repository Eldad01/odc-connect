package com.odc.backend.entite;

import java.io.Serializable;
import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** Clé « une ligne par commentaire et par membre » (j'aime, mention). */
@Embeddable
public class CommentaireUtilisateurId implements Serializable {

    @Column(name = "commentaire_id")
    private Long commentaireId;

    @Column(name = "utilisateur_id")
    private Long utilisateurId;

    protected CommentaireUtilisateurId() {
        // constructeur exigé par JPA
    }

    public CommentaireUtilisateurId(Long commentaireId, Long utilisateurId) {
        this.commentaireId = commentaireId;
        this.utilisateurId = utilisateurId;
    }

    public Long getCommentaireId() {
        return commentaireId;
    }

    public Long getUtilisateurId() {
        return utilisateurId;
    }

    @Override
    public boolean equals(Object autre) {
        return autre instanceof CommentaireUtilisateurId cle
                && Objects.equals(commentaireId, cle.commentaireId)
                && Objects.equals(utilisateurId, cle.utilisateurId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(commentaireId, utilisateurId);
    }
}
