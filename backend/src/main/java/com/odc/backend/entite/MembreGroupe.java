package com.odc.backend.entite;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;

/** Une personne dans un groupe, avec son rôle (table membre_groupe, V7). */
@Entity
@Table(name = "membre_groupe")
public class MembreGroupe {

    @EmbeddedId
    private MembreGroupeId id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId("groupeId")
    @JoinColumn(name = "groupe_id")
    private Groupe groupe;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId("utilisateurId")
    @JoinColumn(name = "utilisateur_id")
    private Utilisateur utilisateur;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    private RoleGroupe role;

    @Column(name = "date_adhesion", nullable = false, updatable = false)
    private LocalDateTime dateAdhesion;

    protected MembreGroupe() {
        // constructeur exigé par JPA
    }

    public MembreGroupe(Groupe groupe, Utilisateur utilisateur, RoleGroupe role, LocalDateTime dateAdhesion) {
        this.id = new MembreGroupeId(groupe.getId(), utilisateur.getId());
        this.groupe = groupe;
        this.utilisateur = utilisateur;
        this.role = role;
        this.dateAdhesion = dateAdhesion;
    }

    public MembreGroupeId getId() {
        return id;
    }

    public Groupe getGroupe() {
        return groupe;
    }

    public Utilisateur getUtilisateur() {
        return utilisateur;
    }

    public RoleGroupe getRole() {
        return role;
    }

    public void setRole(RoleGroupe role) {
        this.role = role;
    }

    public LocalDateTime getDateAdhesion() {
        return dateAdhesion;
    }
}
