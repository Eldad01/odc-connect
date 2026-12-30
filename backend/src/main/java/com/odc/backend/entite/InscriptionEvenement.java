package com.odc.backend.entite;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Inscription d'une personne à un événement (table inscription_evenement, V10). */
@Entity
@Table(name = "inscription_evenement")
public class InscriptionEvenement {

    @EmbeddedId
    private InscriptionEvenementId id;

    @Column(name = "date_inscription", nullable = false, updatable = false)
    private LocalDateTime dateInscription;

    protected InscriptionEvenement() {
        // constructeur exigé par JPA
    }

    public InscriptionEvenement(Long evenementId, Long utilisateurId, LocalDateTime dateInscription) {
        this.id = new InscriptionEvenementId(evenementId, utilisateurId);
        this.dateInscription = dateInscription;
    }

    public InscriptionEvenementId getId() {
        return id;
    }

    public LocalDateTime getDateInscription() {
        return dateInscription;
    }
}
