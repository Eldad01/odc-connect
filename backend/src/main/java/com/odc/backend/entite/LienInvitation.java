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
 * Lien d'invitation vers un groupe (V14). Le jeton n'est jamais gardé : seulement
 * son empreinte SHA-256 et ses 3 derniers caractères, pour l'affichage.
 */
@Entity
@Table(name = "lien_invitation")
public class LienInvitation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "jeton_hache", nullable = false, unique = true, length = 64, updatable = false)
    private String jetonHache;

    @Column(name = "suffixe", nullable = false, length = 3, updatable = false)
    private String suffixe;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "groupe_id", nullable = false, updatable = false)
    private Groupe groupe;

    @Enumerated(EnumType.STRING)
    @Column(name = "statut_formation", nullable = false, length = 20, updatable = false)
    private StatutParcours statutFormation;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 12, updatable = false)
    private TypeLienInvitation type;

    @Column(name = "date_expiration", nullable = false, updatable = false)
    private LocalDateTime dateExpiration;

    /** Nombre d'utilisations permises ; vide : sans limite. */
    @Column(name = "utilisations_max", updatable = false)
    private Integer utilisationsMax;

    @Column(name = "utilisations", nullable = false)
    private int utilisations;

    /** Adresse e-mail imposée (lien réservé à une personne) ; vide : toute adresse. */
    @Column(name = "email_invite", length = 255, updatable = false)
    private String emailInvite;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cree_par", nullable = false, updatable = false)
    private Utilisateur creePar;

    @Column(name = "date_creation", nullable = false, updatable = false)
    private LocalDateTime dateCreation;

    @Column(name = "revoque_le")
    private LocalDateTime revoqueLe;

    protected LienInvitation() {
        // constructeur exigé par JPA
    }

    public LienInvitation(String jetonHache, String suffixe, Groupe groupe, StatutParcours statutFormation,
            TypeLienInvitation type, LocalDateTime dateExpiration, Integer utilisationsMax, String emailInvite,
            Utilisateur creePar, LocalDateTime dateCreation) {
        this.jetonHache = jetonHache;
        this.suffixe = suffixe;
        this.groupe = groupe;
        this.statutFormation = statutFormation;
        this.type = type;
        this.dateExpiration = dateExpiration;
        this.utilisationsMax = utilisationsMax;
        this.emailInvite = emailInvite;
        this.creePar = creePar;
        this.dateCreation = dateCreation;
    }

    /** État du lien : révoqué, puis expiré, puis épuisé, sinon actif. */
    public EtatLienInvitation etat(LocalDateTime maintenant) {
        if (revoqueLe != null) {
            return EtatLienInvitation.REVOQUE;
        }
        if (!dateExpiration.isAfter(maintenant)) {
            return EtatLienInvitation.EXPIRE;
        }
        if (utilisationsMax != null && utilisations >= utilisationsMax) {
            return EtatLienInvitation.EPUISE;
        }
        return EtatLienInvitation.ACTIF;
    }

    public void compterUneUtilisation() {
        utilisations++;
    }

    public void revoquer(LocalDateTime maintenant) {
        if (revoqueLe == null) {
            revoqueLe = maintenant;
        }
    }

    public Long getId() {
        return id;
    }

    public String getSuffixe() {
        return suffixe;
    }

    public Groupe getGroupe() {
        return groupe;
    }

    public StatutParcours getStatutFormation() {
        return statutFormation;
    }

    public TypeLienInvitation getType() {
        return type;
    }

    public LocalDateTime getDateExpiration() {
        return dateExpiration;
    }

    public Integer getUtilisationsMax() {
        return utilisationsMax;
    }

    public int getUtilisations() {
        return utilisations;
    }

    public String getEmailInvite() {
        return emailInvite;
    }

    public Utilisateur getCreePar() {
        return creePar;
    }

    public LocalDateTime getDateCreation() {
        return dateCreation;
    }

    public LocalDateTime getRevoqueLe() {
        return revoqueLe;
    }
}
