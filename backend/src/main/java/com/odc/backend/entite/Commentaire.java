package com.odc.backend.entite;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Commentaire d'une publication (V12) : principal (sans parent) ou réponse à un
 * commentaire principal (un seul niveau). Un commentaire principal supprimé qui
 * a des réponses garde sa place ; son texte n'est plus jamais renvoyé.
 */
@Entity
@Table(name = "commentaire")
public class Commentaire {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "publication_id", nullable = false, updatable = false)
    private Publication publication;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "auteur_id", nullable = false, updatable = false)
    private Utilisateur auteur;

    /** Commentaire principal auquel celui-ci répond ; vide pour un commentaire principal. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_id", updatable = false)
    private Commentaire parent;

    @Column(name = "texte", nullable = false, length = 2000)
    private String texte;

    @Column(name = "date_creation", nullable = false, updatable = false)
    private LocalDateTime dateCreation;

    @Column(name = "supprime_le")
    private LocalDateTime supprimeLe;

    protected Commentaire() {
        // constructeur exigé par JPA
    }

    public Commentaire(Publication publication, Utilisateur auteur, Commentaire parent, String texte,
            LocalDateTime dateCreation) {
        this.publication = publication;
        this.auteur = auteur;
        this.parent = parent;
        this.texte = texte;
        this.dateCreation = dateCreation;
    }

    public boolean estSupprime() {
        return supprimeLe != null;
    }

    /** Garde la place du commentaire (il a des réponses) ; son texte n'est plus renvoyé. */
    public void marquerSupprime(LocalDateTime maintenant) {
        this.supprimeLe = maintenant;
    }

    public Long getId() {
        return id;
    }

    public Publication getPublication() {
        return publication;
    }

    public Utilisateur getAuteur() {
        return auteur;
    }

    public Commentaire getParent() {
        return parent;
    }

    public String getTexte() {
        return texte;
    }

    public LocalDateTime getDateCreation() {
        return dateCreation;
    }

    public LocalDateTime getSupprimeLe() {
        return supprimeLe;
    }
}
