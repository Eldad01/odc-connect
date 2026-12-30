package com.odc.backend.entite;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Mention d'un membre dans une publication (V12). */
@Entity
@Table(name = "mention_publication")
public class MentionPublication {

    @EmbeddedId
    private PublicationUtilisateurId id;

    protected MentionPublication() {
        // constructeur exigé par JPA
    }

    public PublicationUtilisateurId getId() {
        return id;
    }
}
