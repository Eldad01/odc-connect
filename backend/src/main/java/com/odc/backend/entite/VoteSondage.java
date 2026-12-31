package com.odc.backend.entite;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Vote d'un membre à un sondage (V12) : un seul, modifiable tant que le sondage est ouvert. */
@Entity
@Table(name = "vote_sondage")
public class VoteSondage {

    @EmbeddedId
    private PublicationUtilisateurId id;

    @Column(name = "option_id", nullable = false)
    private Long optionId;

    protected VoteSondage() {
        // constructeur exigé par JPA
    }

    public PublicationUtilisateurId getId() {
        return id;
    }

    public Long getOptionId() {
        return optionId;
    }
}
