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

    /** Bannière (V19) : JPG, PNG ou WebP de 5 Mo au plus, sous un nom aléatoire sur le disque. */
    @Column(name = "banniere_nom_origine", length = 255)
    private String banniereNomOrigine;

    @Enumerated(EnumType.STRING)
    @Column(name = "banniere_type", length = 4)
    private TypeImage banniereType;

    @Column(name = "banniere_taille")
    private Long banniereTaille;

    @Column(name = "banniere_emplacement", length = 255)
    private String banniereEmplacement;

    /** Vidéo de présentation (V19) : lien https, durée en minutes, auteur (membre du groupe ou vide). */
    @Column(name = "video_url", length = 500)
    private String videoUrl;

    @Column(name = "video_duree_minutes")
    private Integer videoDureeMinutes;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "video_auteur_id")
    private Utilisateur videoAuteur;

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

    public void attacherBanniere(String nomOrigine, TypeImage type, long taille, String emplacement) {
        this.banniereNomOrigine = nomOrigine;
        this.banniereType = type;
        this.banniereTaille = taille;
        this.banniereEmplacement = emplacement;
    }

    public void retirerBanniere() {
        this.banniereNomOrigine = null;
        this.banniereType = null;
        this.banniereTaille = null;
        this.banniereEmplacement = null;
    }

    /** Vidéo de présentation ; url null l'enlève (avec sa durée et son auteur). */
    public void definirVideo(String url, Integer dureeMinutes, Utilisateur auteur) {
        this.videoUrl = url;
        this.videoDureeMinutes = url == null ? null : dureeMinutes;
        this.videoAuteur = url == null ? null : auteur;
    }

    public String getBanniereNomOrigine() {
        return banniereNomOrigine;
    }

    public TypeImage getBanniereType() {
        return banniereType;
    }

    public Long getBanniereTaille() {
        return banniereTaille;
    }

    public String getBanniereEmplacement() {
        return banniereEmplacement;
    }

    public String getVideoUrl() {
        return videoUrl;
    }

    public Integer getVideoDureeMinutes() {
        return videoDureeMinutes;
    }

    public Utilisateur getVideoAuteur() {
        return videoAuteur;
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
