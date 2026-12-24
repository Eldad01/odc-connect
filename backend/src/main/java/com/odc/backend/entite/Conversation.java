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
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

/**
 * Conversation (V5) : GROUPE d'une formation, ou PRIVEE entre deux personnes
 * (utilisateurA a toujours le plus petit identifiant).
 */
@Entity
@Table(name = "conversation")
public class Conversation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 10)
    private TypeConversation type;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "formation_id")
    private Formation formation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "utilisateur_a_id")
    private Utilisateur utilisateurA;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "utilisateur_b_id")
    private Utilisateur utilisateurB;

    @Column(name = "date_creation", nullable = false, updatable = false)
    private LocalDateTime dateCreation;

    protected Conversation() {
        // constructeur exigé par JPA
    }

    /** Conversation privée : les deux personnes sont rangées par identifiant croissant. */
    public static Conversation privee(Utilisateur un, Utilisateur autre) {
        Conversation conversation = new Conversation();
        conversation.type = TypeConversation.PRIVEE;
        boolean dansLOrdre = un.getId() < autre.getId();
        conversation.utilisateurA = dansLOrdre ? un : autre;
        conversation.utilisateurB = dansLOrdre ? autre : un;
        return conversation;
    }

    @PrePersist
    void avantCreation() {
        if (dateCreation == null) {
            dateCreation = LocalDateTime.now();
        }
    }

    public boolean estPrivee() {
        return type == TypeConversation.PRIVEE;
    }

    /** Pour une conversation privée : l'autre personne que celle donnée. */
    public Utilisateur autre(Long utilisateurId) {
        return utilisateurA.getId().equals(utilisateurId) ? utilisateurB : utilisateurA;
    }

    public Long getId() {
        return id;
    }

    public TypeConversation getType() {
        return type;
    }

    public Formation getFormation() {
        return formation;
    }

    public Utilisateur getUtilisateurA() {
        return utilisateurA;
    }

    public Utilisateur getUtilisateurB() {
        return utilisateurB;
    }

    public LocalDateTime getDateCreation() {
        return dateCreation;
    }
}
