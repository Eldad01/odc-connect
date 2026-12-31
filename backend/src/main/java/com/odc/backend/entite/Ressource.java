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
 * Ressource d'un module Classroom (V13) : une vidéo ou un lien (adresse https),
 * ou un PDF (fichier rangé hors de la base).
 */
@Entity
@Table(name = "ressource")
public class Ressource {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "module_id", nullable = false, updatable = false)
    private ModuleClassroom module;

    @Column(name = "ordre", nullable = false)
    private int ordre;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 5, updatable = false)
    private TypeRessource type;

    @Column(name = "titre", nullable = false, length = 150)
    private String titre;

    @Column(name = "description", length = 2000)
    private String description;

    @Column(name = "url", length = 500)
    private String url;

    @Column(name = "duree_minutes")
    private Integer dureeMinutes;

    @Column(name = "pages")
    private Integer pages;

    @Column(name = "pdf_nom_origine", length = 255)
    private String pdfNomOrigine;

    @Column(name = "pdf_taille")
    private Long pdfTaille;

    @Column(name = "pdf_emplacement", length = 255)
    private String pdfEmplacement;

    @Column(name = "date_ajout", nullable = false, updatable = false)
    private LocalDateTime dateAjout;

    protected Ressource() {
        // constructeur exigé par JPA
    }

    public Ressource(ModuleClassroom module, int ordre, TypeRessource type, LocalDateTime dateAjout) {
        this.module = module;
        this.ordre = ordre;
        this.type = type;
        this.dateAjout = dateAjout;
    }

    public void attacherPdf(String nomOrigine, long taille, String emplacement) {
        this.pdfNomOrigine = nomOrigine;
        this.pdfTaille = taille;
        this.pdfEmplacement = emplacement;
    }

    public boolean aUnPdf() {
        return pdfEmplacement != null;
    }

    public Long getId() {
        return id;
    }

    public ModuleClassroom getModule() {
        return module;
    }

    public int getOrdre() {
        return ordre;
    }

    public void setOrdre(int ordre) {
        this.ordre = ordre;
    }

    public TypeRessource getType() {
        return type;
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

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public Integer getDureeMinutes() {
        return dureeMinutes;
    }

    public void setDureeMinutes(Integer dureeMinutes) {
        this.dureeMinutes = dureeMinutes;
    }

    public Integer getPages() {
        return pages;
    }

    public void setPages(Integer pages) {
        this.pages = pages;
    }

    public String getPdfNomOrigine() {
        return pdfNomOrigine;
    }

    public Long getPdfTaille() {
        return pdfTaille;
    }

    public String getPdfEmplacement() {
        return pdfEmplacement;
    }

    public LocalDateTime getDateAjout() {
        return dateAjout;
    }
}
