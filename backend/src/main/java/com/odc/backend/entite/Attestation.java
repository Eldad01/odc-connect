package com.odc.backend.entite;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

/**
 * Fichier qui prouve une période de formation (RG 13, RG 15). Le fichier est
 * rangé sur le disque ; la base ne garde que ses informations.
 */
@Entity
@Table(name = "attestation")
public class Attestation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Une seule attestation par période. */
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "periode_id", nullable = false, unique = true)
    private PeriodeParcours periode;

    /** Nom du fichier envoyé par le participant, affiché seulement. */
    @Column(name = "nom_origine", nullable = false, length = 255)
    private String nomOrigine;

    @Enumerated(EnumType.STRING)
    @Column(name = "type_fichier", nullable = false, length = 10)
    private TypeFichier typeFichier;

    /** Taille en octets (10 Mo au maximum). */
    @Column(name = "taille", nullable = false)
    private long taille;

    /** Nom aléatoire du fichier sur le disque, jamais le nom envoyé. */
    @Column(name = "emplacement", nullable = false, unique = true, length = 255)
    private String emplacement;

    @Column(name = "date_depot", nullable = false, updatable = false)
    private LocalDateTime dateDepot;

    protected Attestation() {
        // constructeur exigé par JPA
    }

    public Attestation(PeriodeParcours periode, String nomOrigine, TypeFichier typeFichier, long taille,
            String emplacement) {
        this.periode = periode;
        this.nomOrigine = nomOrigine;
        this.typeFichier = typeFichier;
        this.taille = taille;
        this.emplacement = emplacement;
    }

    @PrePersist
    void avantCreation() {
        if (dateDepot == null) {
            dateDepot = LocalDateTime.now();
        }
    }

    public Long getId() {
        return id;
    }

    public PeriodeParcours getPeriode() {
        return periode;
    }

    public String getNomOrigine() {
        return nomOrigine;
    }

    public TypeFichier getTypeFichier() {
        return typeFichier;
    }

    public long getTaille() {
        return taille;
    }

    public String getEmplacement() {
        return emplacement;
    }

    public LocalDateTime getDateDepot() {
        return dateDepot;
    }
}