package com.odc.backend.entite;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Parcours Classroom d'un groupe (V13) : un seul par groupe. */
@Entity
@Table(name = "parcours_groupe")
public class ParcoursGroupe {

    @Id
    @Column(name = "groupe_id")
    private Long groupeId;

    @Column(name = "titre", nullable = false, length = 150)
    private String titre;

    @Column(name = "description", length = 2000)
    private String description;

    @Column(name = "date_creation", nullable = false, updatable = false)
    private LocalDateTime dateCreation;

    protected ParcoursGroupe() {
        // constructeur exigé par JPA
    }

    public ParcoursGroupe(Long groupeId, String titre, String description, LocalDateTime dateCreation) {
        this.groupeId = groupeId;
        this.titre = titre;
        this.description = description;
        this.dateCreation = dateCreation;
    }

    public Long getGroupeId() {
        return groupeId;
    }

    public String getTitre() {
        return titre;
    }

    public void setTitre(String titre) {
        this.titre = titre;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public LocalDateTime getDateCreation() {
        return dateCreation;
    }
}
