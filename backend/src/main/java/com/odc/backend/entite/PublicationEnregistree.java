package com.odc.backend.entite;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Publication enregistrée (signet) par un membre (V11). */
@Entity
@Table(name = "publication_enregistree")
public class PublicationEnregistree {

    @EmbeddedId
    private PublicationUtilisateurId id;

    @Column(name = "date_enregistrement", nullable = false, insertable = false, updatable = false)
    private LocalDateTime dateEnregistrement;

    protected PublicationEnregistree() {
        // constructeur exigé par JPA
    }

    public PublicationUtilisateurId getId() {
        return id;
    }

    public LocalDateTime getDateEnregistrement() {
        return dateEnregistrement;
    }
}
