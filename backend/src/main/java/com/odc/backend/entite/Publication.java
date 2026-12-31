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
 * Publication du fil de la communauté (V11) : d'un groupe, ou de toute la
 * communauté (groupe vide). Une seule pièce jointe : une image ou un lien.
 */
@Entity
@Table(name = "publication")
public class Publication {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "auteur_id", nullable = false)
    private Utilisateur auteur;

    /** Groupe de la publication ; vide : toute la communauté. Ne change pas après la publication. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "groupe_id", updatable = false)
    private Groupe groupe;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "categorie_id", nullable = false)
    private CategoriePublication categorie;

    @Column(name = "titre", length = 150)
    private String titre;

    @Column(name = "texte", nullable = false, length = 5000)
    private String texte;

    /** Lien (https) ; jamais en même temps qu'une image. */
    @Column(name = "lien", length = 500)
    private String lien;

    @Column(name = "image_nom_origine", length = 255)
    private String imageNomOrigine;

    @Enumerated(EnumType.STRING)
    @Column(name = "image_type", length = 4)
    private TypeImage imageType;

    @Column(name = "image_taille")
    private Long imageTaille;

    @Column(name = "image_emplacement", length = 255)
    private String imageEmplacement;

    /** Vidéo hébergée ailleurs (lien https, V19) ; durée facultative, en minutes. */
    @Column(name = "video_url", length = 500)
    private String videoUrl;

    @Column(name = "video_duree_minutes")
    private Integer videoDureeMinutes;

    /** Fichier PDF joint (V19), 10 Mo au plus, sous un nom aléatoire sur le disque. */
    @Column(name = "fichier_nom_origine", length = 255)
    private String fichierNomOrigine;

    @Column(name = "fichier_taille")
    private Long fichierTaille;

    @Column(name = "fichier_emplacement", length = 255)
    private String fichierEmplacement;

    @Column(name = "date_creation", nullable = false, updatable = false)
    private LocalDateTime dateCreation;

    @Column(name = "date_modification")
    private LocalDateTime dateModification;

    protected Publication() {
        // constructeur exigé par JPA
    }

    public Publication(Utilisateur auteur, Groupe groupe, LocalDateTime dateCreation) {
        this.auteur = auteur;
        this.groupe = groupe;
        this.dateCreation = dateCreation;
    }

    public boolean aUneImage() {
        return imageEmplacement != null;
    }

    public void attacherImage(String nomOrigine, TypeImage type, long taille, String emplacement) {
        this.imageNomOrigine = nomOrigine;
        this.imageType = type;
        this.imageTaille = taille;
        this.imageEmplacement = emplacement;
    }

    public void retirerImage() {
        this.imageNomOrigine = null;
        this.imageType = null;
        this.imageTaille = null;
        this.imageEmplacement = null;
    }

    public boolean aUnFichier() {
        return fichierEmplacement != null;
    }

    public void attacherFichier(String nomOrigine, long taille, String emplacement) {
        this.fichierNomOrigine = nomOrigine;
        this.fichierTaille = taille;
        this.fichierEmplacement = emplacement;
    }

    public void retirerFichier() {
        this.fichierNomOrigine = null;
        this.fichierTaille = null;
        this.fichierEmplacement = null;
    }

    /** Vidéo (lien https) et sa durée en minutes ; null pour l'enlever. */
    public void definirVideo(String url, Integer dureeMinutes) {
        this.videoUrl = url;
        this.videoDureeMinutes = url == null ? null : dureeMinutes;
    }

    public String getVideoUrl() {
        return videoUrl;
    }

    public Integer getVideoDureeMinutes() {
        return videoDureeMinutes;
    }

    public String getFichierNomOrigine() {
        return fichierNomOrigine;
    }

    public Long getFichierTaille() {
        return fichierTaille;
    }

    public String getFichierEmplacement() {
        return fichierEmplacement;
    }

    public Long getId() {
        return id;
    }

    public Utilisateur getAuteur() {
        return auteur;
    }

    public Groupe getGroupe() {
        return groupe;
    }

    public CategoriePublication getCategorie() {
        return categorie;
    }

    public void setCategorie(CategoriePublication categorie) {
        this.categorie = categorie;
    }

    public String getTitre() {
        return titre;
    }

    public void setTitre(String titre) {
        this.titre = titre;
    }

    public String getTexte() {
        return texte;
    }

    public void setTexte(String texte) {
        this.texte = texte;
    }

    public String getLien() {
        return lien;
    }

    public void setLien(String lien) {
        this.lien = lien;
    }

    public String getImageNomOrigine() {
        return imageNomOrigine;
    }

    public TypeImage getImageType() {
        return imageType;
    }

    public Long getImageTaille() {
        return imageTaille;
    }

    public String getImageEmplacement() {
        return imageEmplacement;
    }

    public LocalDateTime getDateCreation() {
        return dateCreation;
    }

    public LocalDateTime getDateModification() {
        return dateModification;
    }

    public void setDateModification(LocalDateTime dateModification) {
        this.dateModification = dateModification;
    }
}
