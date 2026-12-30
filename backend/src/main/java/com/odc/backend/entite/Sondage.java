package com.odc.backend.entite;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

/**
 * Sondage, pièce jointe d'une publication (V12) : une question, 2 à 5 options,
 * ouvert 3, 7 ou 14 jours. Il ne change plus après sa création.
 */
@Entity
@Table(name = "sondage")
public class Sondage {

    /** Identifiant de la publication du sondage. */
    @Id
    @Column(name = "publication_id")
    private Long publicationId;

    @Column(name = "question", nullable = false, length = 200)
    private String question;

    @Column(name = "duree_jours", nullable = false)
    private int dureeJours;

    @Column(name = "date_fin", nullable = false)
    private LocalDateTime dateFin;

    @OneToMany(mappedBy = "sondage", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("ordre")
    private List<OptionSondage> options = new ArrayList<>();

    protected Sondage() {
        // constructeur exigé par JPA
    }

    public Sondage(Long publicationId, String question, int dureeJours, LocalDateTime debut, List<String> libelles) {
        this.publicationId = publicationId;
        this.question = question;
        this.dureeJours = dureeJours;
        this.dateFin = debut.plusDays(dureeJours);
        for (int ordre = 0; ordre < libelles.size(); ordre++) {
            options.add(new OptionSondage(this, ordre, libelles.get(ordre)));
        }
    }

    public boolean estOuvert(LocalDateTime maintenant) {
        return maintenant.isBefore(dateFin);
    }

    public Long getPublicationId() {
        return publicationId;
    }

    public String getQuestion() {
        return question;
    }

    public int getDureeJours() {
        return dureeJours;
    }

    public LocalDateTime getDateFin() {
        return dateFin;
    }

    public List<OptionSondage> getOptions() {
        return options;
    }
}
