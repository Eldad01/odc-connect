package com.odc.backend.entite;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

/** Offre notée « J'ai candidaté » par un participant (US 11, RG 16). */
@Entity
@Table(name = "candidature")
public class Candidature {

    @EmbeddedId
    private CandidatureId id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId("participantId")
    @JoinColumn(name = "participant_id")
    private Utilisateur participant;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId("offreId")
    @JoinColumn(name = "offre_id")
    private Offre offre;

    @Column(name = "date_candidature", nullable = false)
    private LocalDateTime dateCandidature;

    protected Candidature() {
        // constructeur exigé par JPA
    }

    public Candidature(Utilisateur participant, Offre offre) {
        this.id = new CandidatureId(participant.getId(), offre.getId());
        this.participant = participant;
        this.offre = offre;
    }

    @PrePersist
    void avantCreation() {
        if (dateCandidature == null) {
            dateCandidature = LocalDateTime.now();
        }
    }

    public CandidatureId getId() {
        return id;
    }

    public Utilisateur getParticipant() {
        return participant;
    }

    public Offre getOffre() {
        return offre;
    }

    public LocalDateTime getDateCandidature() {
        return dateCandidature;
    }
}