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

/** Demande d'un membre pour rejoindre un groupe (table demande_adhesion, V16), traitée par un administrateur. */
@Entity
@Table(name = "demande_adhesion")
public class DemandeAdhesion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "groupe_id", nullable = false)
    private Groupe groupe;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "utilisateur_id", nullable = false)
    private Utilisateur demandeur;

    @Column(name = "message", length = 500)
    private String message;

    @Enumerated(EnumType.STRING)
    @Column(name = "statut", nullable = false, length = 10)
    private StatutDemande statut;

    @Column(name = "date_demande", nullable = false)
    private LocalDateTime dateDemande;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "traite_par_id")
    private Utilisateur traitePar;

    @Column(name = "date_traitement")
    private LocalDateTime dateTraitement;

    @Column(name = "motif_refus", length = 500)
    private String motifRefus;

    protected DemandeAdhesion() {
        // constructeur exigé par JPA
    }

    public DemandeAdhesion(Groupe groupe, Utilisateur demandeur, String message, LocalDateTime maintenant) {
        this.groupe = groupe;
        this.demandeur = demandeur;
        this.message = message;
        this.statut = StatutDemande.EN_ATTENTE;
        this.dateDemande = maintenant;
    }

    /** Accepte ou refuse la demande (motif seulement pour un refus). */
    public void traiter(StatutDemande decision, String motif, Utilisateur administrateur, LocalDateTime maintenant) {
        this.statut = decision;
        this.motifRefus = decision == StatutDemande.REFUSEE ? motif : null;
        this.traitePar = administrateur;
        this.dateTraitement = maintenant;
    }

    public Long getId() {
        return id;
    }

    public Groupe getGroupe() {
        return groupe;
    }

    public Utilisateur getDemandeur() {
        return demandeur;
    }

    public String getMessage() {
        return message;
    }

    public StatutDemande getStatut() {
        return statut;
    }

    public LocalDateTime getDateDemande() {
        return dateDemande;
    }

    public Utilisateur getTraitePar() {
        return traitePar;
    }

    public LocalDateTime getDateTraitement() {
        return dateTraitement;
    }

    public String getMotifRefus() {
        return motifRefus;
    }
}
