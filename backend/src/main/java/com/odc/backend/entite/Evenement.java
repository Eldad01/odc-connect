package com.odc.backend.entite;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;

/**
 * Événement (table evenement, V10) : atelier, webinaire, rencontre ou alumni,
 * d'un groupe ou de toute la communauté (groupe vide).
 */
@Entity
@Table(name = "evenement")
public class Evenement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "titre", nullable = false, length = 150)
    private String titre;

    @Column(name = "description", length = 5000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 10)
    private TypeEvenement type;

    @Column(name = "debut", nullable = false)
    private LocalDateTime debut;

    @Column(name = "fin", nullable = false)
    private LocalDateTime fin;

    @Enumerated(EnumType.STRING)
    @Column(name = "format", nullable = false, length = 10)
    private FormatEvenement format;

    @Column(name = "lieu", length = 150)
    private String lieu;

    /** Lien Visio (https) : renvoyé seulement aux inscrits et à l'administrateur. */
    @Column(name = "lien_visio", length = 500)
    private String lienVisio;

    /** Nombre de places ; vide : illimité. */
    @Column(name = "places")
    private Integer places;

    /** Groupe de l'événement ; vide : toute la communauté. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "groupe_id")
    private Groupe groupe;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organisateur_id", nullable = false)
    private Utilisateur organisateur;

    @Column(name = "date_creation", nullable = false, updatable = false)
    private LocalDateTime dateCreation;

    /** Déroulé, dans l'ordre. */
    @ElementCollection
    @CollectionTable(name = "evenement_deroule", joinColumns = @JoinColumn(name = "evenement_id"))
    @OrderColumn(name = "ordre")
    private List<EtapeDeroule> deroule = new ArrayList<>();

    protected Evenement() {
        // constructeur exigé par JPA
    }

    public Evenement(Utilisateur organisateur, LocalDateTime dateCreation) {
        this.organisateur = organisateur;
        this.dateCreation = dateCreation;
    }

    /** Vrai si l'événement a commencé et n'est pas fini. */
    public boolean estEnCours(LocalDateTime maintenant) {
        return !debut.isAfter(maintenant) && fin.isAfter(maintenant);
    }

    /** Vrai si l'événement a commencé (en cours ou fini). */
    public boolean aCommence(LocalDateTime maintenant) {
        return !debut.isAfter(maintenant);
    }

    public Long getId() {
        return id;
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

    public TypeEvenement getType() {
        return type;
    }

    public void setType(TypeEvenement type) {
        this.type = type;
    }

    public LocalDateTime getDebut() {
        return debut;
    }

    public void setDebut(LocalDateTime debut) {
        this.debut = debut;
    }

    public LocalDateTime getFin() {
        return fin;
    }

    public void setFin(LocalDateTime fin) {
        this.fin = fin;
    }

    public FormatEvenement getFormat() {
        return format;
    }

    public void setFormat(FormatEvenement format) {
        this.format = format;
    }

    public String getLieu() {
        return lieu;
    }

    public void setLieu(String lieu) {
        this.lieu = lieu;
    }

    public String getLienVisio() {
        return lienVisio;
    }

    public void setLienVisio(String lienVisio) {
        this.lienVisio = lienVisio;
    }

    public Integer getPlaces() {
        return places;
    }

    public void setPlaces(Integer places) {
        this.places = places;
    }

    public Groupe getGroupe() {
        return groupe;
    }

    public void setGroupe(Groupe groupe) {
        this.groupe = groupe;
    }

    public Utilisateur getOrganisateur() {
        return organisateur;
    }

    public LocalDateTime getDateCreation() {
        return dateCreation;
    }

    public List<EtapeDeroule> getDeroule() {
        return deroule;
    }

    public void setDeroule(List<EtapeDeroule> etapes) {
        this.deroule.clear();
        this.deroule.addAll(etapes);
    }
}
