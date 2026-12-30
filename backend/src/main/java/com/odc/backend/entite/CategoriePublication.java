package com.odc.backend.entite;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Catégorie d'une publication (V11), par exemple « Entraide » ; certaines sont réservées aux administrateurs. */
@Entity
@Table(name = "categorie_publication")
public class CategoriePublication {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "libelle", nullable = false, length = 60)
    private String libelle;

    @Column(name = "ordre", nullable = false)
    private int ordre;

    @Column(name = "reservee_admin", nullable = false)
    private boolean reserveeAdmin;

    protected CategoriePublication() {
        // constructeur exigé par JPA
    }

    public CategoriePublication(String libelle, int ordre, boolean reserveeAdmin) {
        this.libelle = libelle;
        this.ordre = ordre;
        this.reserveeAdmin = reserveeAdmin;
    }

    public Long getId() {
        return id;
    }

    public String getLibelle() {
        return libelle;
    }

    public void setLibelle(String libelle) {
        this.libelle = libelle;
    }

    public int getOrdre() {
        return ordre;
    }

    public void setOrdre(int ordre) {
        this.ordre = ordre;
    }

    public boolean isReserveeAdmin() {
        return reserveeAdmin;
    }

    public void setReserveeAdmin(boolean reserveeAdmin) {
        this.reserveeAdmin = reserveeAdmin;
    }
}
