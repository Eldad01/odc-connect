package com.odc.backend.entite;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** « J'aime » d'un membre sur une publication (V11). */
@Entity
@Table(name = "reaction_publication")
public class ReactionPublication {

    @EmbeddedId
    private PublicationUtilisateurId id;

    @Column(name = "date_reaction", nullable = false, insertable = false, updatable = false)
    private LocalDateTime dateReaction;

    protected ReactionPublication() {
        // constructeur exigé par JPA
    }

    public PublicationUtilisateurId getId() {
        return id;
    }

    public LocalDateTime getDateReaction() {
        return dateReaction;
    }
}
