package com.odc.backend.entite;

import java.io.Serializable;
import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** Clé « une ligne par publication et par membre » (j'aime, signet). */
@Embeddable
public class PublicationUtilisateurId implements Serializable {

    @Column(name = "publication_id")
    private Long publicationId;

    @Column(name = "utilisateur_id")
    private Long utilisateurId;

    protected PublicationUtilisateurId() {
        // constructeur exigé par JPA
    }

    public PublicationUtilisateurId(Long publicationId, Long utilisateurId) {
        this.publicationId = publicationId;
        this.utilisateurId = utilisateurId;
    }

    public Long getPublicationId() {
        return publicationId;
    }

    public Long getUtilisateurId() {
        return utilisateurId;
    }

    @Override
    public boolean equals(Object autre) {
        return autre instanceof PublicationUtilisateurId cle
                && Objects.equals(publicationId, cle.publicationId)
                && Objects.equals(utilisateurId, cle.utilisateurId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(publicationId, utilisateurId);
    }
}
