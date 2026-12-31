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
 * Une photo de la galerie d'un groupe (table photo_groupe, V19) : image JPG, PNG ou
 * WebP de 5 Mo au plus, sous un nom aléatoire sur le disque, avec une légende
 * facultative de 150 caractères. 30 photos au plus par groupe.
 */
@Entity
@Table(name = "photo_groupe")
public class PhotoGroupe {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "groupe_id", nullable = false, updatable = false)
    private Groupe groupe;

    @Column(name = "legende", length = 150)
    private String legende;

    @Column(name = "nom_origine", nullable = false, length = 255)
    private String nomOrigine;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 4)
    private TypeImage type;

    @Column(name = "taille", nullable = false)
    private long taille;

    @Column(name = "emplacement", nullable = false, length = 255, updatable = false)
    private String emplacement;

    /** Qui l'a ajoutée (vide si son compte est supprimé). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ajoutee_par_id")
    private Utilisateur ajouteePar;

    @Column(name = "date_ajout", nullable = false, updatable = false)
    private LocalDateTime dateAjout;

    protected PhotoGroupe() {
        // constructeur exigé par JPA
    }

    public PhotoGroupe(Groupe groupe, String legende, String nomOrigine, TypeImage type, long taille,
            String emplacement, Utilisateur ajouteePar, LocalDateTime dateAjout) {
        this.groupe = groupe;
        this.legende = legende;
        this.nomOrigine = nomOrigine;
        this.type = type;
        this.taille = taille;
        this.emplacement = emplacement;
        this.ajouteePar = ajouteePar;
        this.dateAjout = dateAjout;
    }

    public Long getId() {
        return id;
    }

    public Groupe getGroupe() {
        return groupe;
    }

    public String getLegende() {
        return legende;
    }

    public void setLegende(String legende) {
        this.legende = legende;
    }

    public String getNomOrigine() {
        return nomOrigine;
    }

    public TypeImage getType() {
        return type;
    }

    public long getTaille() {
        return taille;
    }

    public String getEmplacement() {
        return emplacement;
    }

    public Utilisateur getAjouteePar() {
        return ajouteePar;
    }

    public LocalDateTime getDateAjout() {
        return dateAjout;
    }
}
