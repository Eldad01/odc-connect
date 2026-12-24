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
 * Demande de contact d'un participant à un participant d'une autre formation
 * (V5) ; une seule ligne par demandeur et destinataire.
 */
@Entity
@Table(name = "demande_contact")
public class DemandeContact {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "demandeur_id", nullable = false)
    private Utilisateur demandeur;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "destinataire_id", nullable = false)
    private Utilisateur destinataire;

    @Enumerated(EnumType.STRING)
    @Column(name = "statut", nullable = false, length = 10)
    private StatutDemande statut;

    @Column(name = "date_demande", nullable = false)
    private LocalDateTime dateDemande;

    @Column(name = "date_reponse")
    private LocalDateTime dateReponse;

    protected DemandeContact() {
        // constructeur exigé par JPA
    }

    public DemandeContact(Utilisateur demandeur, Utilisateur destinataire, LocalDateTime maintenant) {
        this.demandeur = demandeur;
        this.destinataire = destinataire;
        this.statut = StatutDemande.EN_ATTENTE;
        this.dateDemande = maintenant;
    }

    /** Une demande refusée renvoyée repasse en attente. */
    public void renvoyer(LocalDateTime maintenant) {
        statut = StatutDemande.EN_ATTENTE;
        dateDemande = maintenant;
        dateReponse = null;
    }

    public void repondre(StatutDemande decision, LocalDateTime maintenant) {
        statut = decision;
        dateReponse = maintenant;
    }

    public Long getId() {
        return id;
    }

    public Utilisateur getDemandeur() {
        return demandeur;
    }

    public Utilisateur getDestinataire() {
        return destinataire;
    }

    public StatutDemande getStatut() {
        return statut;
    }

    public LocalDateTime getDateDemande() {
        return dateDemande;
    }

    public LocalDateTime getDateReponse() {
        return dateReponse;
    }
}
