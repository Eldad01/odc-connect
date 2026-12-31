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

/** Signalement d'un message ou d'un membre, traité par un administrateur (V5). */
@Entity
@Table(name = "signalement")
public class Signalement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "auteur_id", nullable = false)
    private Utilisateur auteur;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "message_id")
    private Message message;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "membre_id")
    private Utilisateur membre;

    /** V16 : motif choisi dans la liste ; « motif » garde le texte (ou le libellé s'il n'y a pas de texte). */
    @Enumerated(EnumType.STRING)
    @Column(name = "categorie", nullable = false, length = 20)
    private CategorieSignalement categorie = CategorieSignalement.AUTRE;

    @Column(name = "motif", nullable = false, length = 500)
    private String motif;

    @Enumerated(EnumType.STRING)
    @Column(name = "statut", nullable = false, length = 10)
    private StatutSignalement statut;

    @Column(name = "date_signalement", nullable = false)
    private LocalDateTime dateSignalement;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "traite_par_id")
    private Utilisateur traitePar;

    @Column(name = "date_traitement")
    private LocalDateTime dateTraitement;

    protected Signalement() {
        // constructeur exigé par JPA
    }

    public Signalement(Utilisateur auteur, Message message, Utilisateur membre, String motif,
            LocalDateTime maintenant) {
        this.auteur = auteur;
        this.message = message;
        this.membre = membre;
        this.motif = motif;
        this.statut = StatutSignalement.OUVERT;
        this.dateSignalement = maintenant;
    }

    public Signalement(Utilisateur auteur, Message message, Utilisateur membre, CategorieSignalement categorie,
            String motif, LocalDateTime maintenant) {
        this(auteur, message, membre, motif, maintenant);
        this.categorie = categorie;
    }

    public CategorieSignalement getCategorie() {
        return categorie;
    }

    public void traiter(Utilisateur administrateur, LocalDateTime maintenant) {
        statut = StatutSignalement.TRAITE;
        traitePar = administrateur;
        dateTraitement = maintenant;
    }

    public Long getId() {
        return id;
    }

    public Utilisateur getAuteur() {
        return auteur;
    }

    public Message getMessage() {
        return message;
    }

    public Utilisateur getMembre() {
        return membre;
    }

    public String getMotif() {
        return motif;
    }

    public StatutSignalement getStatut() {
        return statut;
    }

    public LocalDateTime getDateSignalement() {
        return dateSignalement;
    }

    public Utilisateur getTraitePar() {
        return traitePar;
    }

    public LocalDateTime getDateTraitement() {
        return dateTraitement;
    }
}
