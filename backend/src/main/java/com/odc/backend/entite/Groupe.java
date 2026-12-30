package com.odc.backend.entite;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Groupe : une promotion d'une formation, par exemple « Full Stack 2026 » pour
 * la formation Développement web (table groupe, V7).
 */
@Entity
@Table(name = "groupe")
public class Groupe {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "formation_id", nullable = false)
    private Formation formation;

    @Column(name = "intitule", nullable = false, length = 150)
    private String intitule;

    @Column(name = "description", length = 1000)
    private String description;

    @Column(name = "date_creation", nullable = false, updatable = false)
    private LocalDateTime dateCreation;

    protected Groupe() {
        // constructeur exigé par JPA
    }

    public Groupe(Formation formation, String intitule, String description, LocalDateTime dateCreation) {
        this.formation = formation;
        this.intitule = intitule;
        this.description = description;
        this.dateCreation = dateCreation;
    }

    /** Change la formation, l'intitulé et la description (la date de création ne change pas). */
    public void modifier(Formation formation, String intitule, String description) {
        this.formation = formation;
        this.intitule = intitule;
        this.description = description;
    }

    public Long getId() {
        return id;
    }

    public Formation getFormation() {
        return formation;
    }

    public String getIntitule() {
        return intitule;
    }

    public String getDescription() {
        return description;
    }

    public LocalDateTime getDateCreation() {
        return dateCreation;
    }
}
