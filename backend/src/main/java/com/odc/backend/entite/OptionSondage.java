package com.odc.backend.entite;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Une option d'un sondage (V12). */
@Entity
@Table(name = "option_sondage")
public class OptionSondage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "publication_id", nullable = false)
    private Sondage sondage;

    @Column(name = "ordre", nullable = false)
    private int ordre;

    @Column(name = "libelle", nullable = false, length = 100)
    private String libelle;

    protected OptionSondage() {
        // constructeur exigé par JPA
    }

    OptionSondage(Sondage sondage, int ordre, String libelle) {
        this.sondage = sondage;
        this.ordre = ordre;
        this.libelle = libelle;
    }

    public Long getId() {
        return id;
    }

    public int getOrdre() {
        return ordre;
    }

    public String getLibelle() {
        return libelle;
    }
}
