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
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

/**
 * Message texte d'une conversation (V5). Un message supprimé par la modération
 * reste en base, marqué supprimé, et n'est plus affiché.
 */
@Entity
@Table(name = "message")
public class Message {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id", nullable = false)
    private Conversation conversation;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "expediteur_id", nullable = false)
    private Utilisateur expediteur;

    @Column(name = "contenu", nullable = false, length = 2000)
    private String contenu;

    @Column(name = "date_envoi", nullable = false, updatable = false)
    private LocalDateTime dateEnvoi;

    @Column(name = "epingle", nullable = false)
    private boolean epingle;

    @Column(name = "supprime_le")
    private LocalDateTime supprimeLe;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "supprime_par_id")
    private Utilisateur supprimePar;

    protected Message() {
        // constructeur exigé par JPA
    }

    public Message(Conversation conversation, Utilisateur expediteur, String contenu) {
        this.conversation = conversation;
        this.expediteur = expediteur;
        this.contenu = contenu;
    }

    @PrePersist
    void avantCreation() {
        if (dateEnvoi == null) {
            dateEnvoi = LocalDateTime.now();
        }
    }

    /** Marque le message supprimé par la modération (le contenu n'est plus affiché). */
    public void supprimer(Utilisateur administrateur, LocalDateTime maintenant) {
        if (supprimeLe == null) {
            supprimeLe = maintenant;
            supprimePar = administrateur;
        }
    }

    public boolean estSupprime() {
        return supprimeLe != null;
    }

    public Long getId() {
        return id;
    }

    public Conversation getConversation() {
        return conversation;
    }

    public Utilisateur getExpediteur() {
        return expediteur;
    }

    public String getContenu() {
        return contenu;
    }

    public LocalDateTime getDateEnvoi() {
        return dateEnvoi;
    }

    public boolean isEpingle() {
        return epingle;
    }

    public void setEpingle(boolean epingle) {
        this.epingle = epingle;
    }

    public LocalDateTime getSupprimeLe() {
        return supprimeLe;
    }

    public Utilisateur getSupprimePar() {
        return supprimePar;
    }
}
