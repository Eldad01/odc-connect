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
import jakarta.persistence.UniqueConstraint;

/**
 * Notification d'un utilisateur (colonne participant_id, ADMIN compris depuis
 * la V5). Offres : une seule par participant, offre et type. Messagerie : pas
 * d'offre, mais la personne liée et, pour un message, la conversation.
 */
@Entity
@Table(name = "notification",
        uniqueConstraints = @UniqueConstraint(name = "uk_notification", columnNames = {"participant_id", "offre_id", "type"}))
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "participant_id", nullable = false)
    private Utilisateur participant;

    /** Vide pour les notifications de la messagerie. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "offre_id")
    private Offre offre;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 30)
    private TypeNotification type;

    @Column(name = "date_envoi", nullable = false)
    private LocalDateTime dateEnvoi;

    @Column(name = "lue", nullable = false)
    private boolean lue;

    /** Personne à l'origine de la notification (messagerie). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "utilisateur_lie_id")
    private Utilisateur utilisateurLie;

    /** Conversation du nouveau message (NOUVEAU_MESSAGE). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "conversation_id")
    private Conversation conversation;

    /** V15 : groupe, publication, commentaire, événement ou signalement concernés. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "groupe_id")
    private Groupe groupe;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "publication_id")
    private Publication publication;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "commentaire_id")
    private Commentaire commentaire;

    /** Vide une fois l'événement supprimé (EVENEMENT_ANNULE) : le titre reste dans « titre ». */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "evenement_id")
    private Evenement evenement;

    @Column(name = "signalement_id")
    private Long signalementId;

    /** V16 : la demande d'adhésion acceptée ou refusée. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "demande_adhesion_id")
    private DemandeAdhesion demandeAdhesion;

    /** Copie du titre de l'événement, gardée même après sa suppression. */
    @Column(name = "titre", length = 200)
    private String titre;

    protected Notification() {
        // constructeur exigé par JPA
    }

    public Notification(Utilisateur participant, Offre offre, TypeNotification type) {
        this.participant = participant;
        this.offre = offre;
        this.type = type;
    }

    /** Notification de la messagerie : liée à une personne (et à une conversation pour un message). */
    public Notification(Utilisateur destinataire, TypeNotification type, Utilisateur utilisateurLie,
            Conversation conversation) {
        this.participant = destinataire;
        this.type = type;
        this.utilisateurLie = utilisateurLie;
        this.conversation = conversation;
    }

    @PrePersist
    void avantCreation() {
        if (dateEnvoi == null) {
            dateEnvoi = LocalDateTime.now();
        }
    }

    public Long getId() {
        return id;
    }

    public Utilisateur getParticipant() {
        return participant;
    }

    public void setParticipant(Utilisateur participant) {
        this.participant = participant;
    }

    public Offre getOffre() {
        return offre;
    }

    public void setOffre(Offre offre) {
        this.offre = offre;
    }

    public TypeNotification getType() {
        return type;
    }

    public void setType(TypeNotification type) {
        this.type = type;
    }

    public LocalDateTime getDateEnvoi() {
        return dateEnvoi;
    }

    public void setDateEnvoi(LocalDateTime dateEnvoi) {
        this.dateEnvoi = dateEnvoi;
    }

    public boolean isLue() {
        return lue;
    }

    public void setLue(boolean lue) {
        this.lue = lue;
    }

    public Utilisateur getUtilisateurLie() {
        return utilisateurLie;
    }

    public void setUtilisateurLie(Utilisateur utilisateurLie) {
        this.utilisateurLie = utilisateurLie;
    }

    public Conversation getConversation() {
        return conversation;
    }

    public Groupe getGroupe() {
        return groupe;
    }

    public Publication getPublication() {
        return publication;
    }

    public Commentaire getCommentaire() {
        return commentaire;
    }

    public Evenement getEvenement() {
        return evenement;
    }

    public DemandeAdhesion getDemandeAdhesion() {
        return demandeAdhesion;
    }

    public Long getSignalementId() {
        return signalementId;
    }

    public String getTitre() {
        return titre;
    }
}
