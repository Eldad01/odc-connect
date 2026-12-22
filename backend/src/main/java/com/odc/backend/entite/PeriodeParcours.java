package com.odc.backend.entite;

import java.time.LocalDate;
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
 * Une session suivie dans une formation, vérifiée séparément par
 * l'administrateur (US 10, RG 13).
 */
@Entity
@Table(name = "periode_parcours")
public class PeriodeParcours {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "parcours_id", nullable = false)
    private Parcours parcours;

    /** Facultative : l'administrateur ne la donne pas à l'inscription. */
    @Column(name = "date_debut")
    private LocalDate dateDebut;

    @Column(name = "date_fin")
    private LocalDate dateFin;

    @Enumerated(EnumType.STRING)
    @Column(name = "statut", nullable = false, length = 20)
    private StatutParcours statut;

    @Column(name = "certificat_obtenu", nullable = false)
    private boolean certificatObtenu;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification", nullable = false, length = 20)
    private StatutVerification verification = StatutVerification.EN_ATTENTE;

    /** Obligatoire si la période est refusée (contrainte ck_periode_motif). */
    @Column(name = "motif_refus", length = 500)
    private String motifRefus;

    @Column(name = "date_declaration", nullable = false, updatable = false)
    private LocalDateTime dateDeclaration;

    protected PeriodeParcours() {
        // constructeur exigé par JPA
    }

    /**
     * Appelé seulement par Parcours.ajouterPeriode, pour garder le lien dans les
     * deux sens.
     */
    PeriodeParcours(Parcours parcours, StatutParcours statut, LocalDate dateDebut, LocalDate dateFin,
            boolean certificatObtenu) {
        this.parcours = parcours;
        this.statut = statut;
        this.dateDebut = dateDebut;
        this.dateFin = dateFin;
        this.certificatObtenu = certificatObtenu;
    }

    @PrePersist
    void avantCreation() {
        if (dateDeclaration == null) {
            dateDeclaration = LocalDateTime.now();
        }
    }

    /**
     * L'administrateur valide la période (ou l'inscription la crée déjà validée).
     */
    public void valider() {
        this.verification = StatutVerification.VALIDE;
        this.motifRefus = null;
    }

    /** L'administrateur refuse la période ; le motif est obligatoire. */
    public void refuser(String motif) {
        if (motif == null || motif.isBlank()) {
            throw new IllegalArgumentException("Le motif du refus est obligatoire.");
        }
        this.verification = StatutVerification.REFUSE;
        this.motifRefus = motif.strip();
    }

    /**
     * Le participant a modifié une période refusée ou en attente : elle repart
     * en vérification, sans ancien motif de refus (US 10, tâche 4).
     */
    public void remettreEnAttente() {
        this.verification = StatutVerification.EN_ATTENTE;
        this.motifRefus = null;
    }

    public Long getId() {
        return id;
    }

    public Parcours getParcours() {
        return parcours;
    }

    public LocalDate getDateDebut() {
        return dateDebut;
    }

    public void setDateDebut(LocalDate dateDebut) {
        this.dateDebut = dateDebut;
    }

    public LocalDate getDateFin() {
        return dateFin;
    }

    public void setDateFin(LocalDate dateFin) {
        this.dateFin = dateFin;
    }

    public StatutParcours getStatut() {
        return statut;
    }

    public void setStatut(StatutParcours statut) {
        this.statut = statut;
    }

    public boolean isCertificatObtenu() {
        return certificatObtenu;
    }

    public void setCertificatObtenu(boolean certificatObtenu) {
        this.certificatObtenu = certificatObtenu;
    }

    public StatutVerification getVerification() {
        return verification;
    }

    public String getMotifRefus() {
        return motifRefus;
    }

    public LocalDateTime getDateDeclaration() {
        return dateDeclaration;
    }
}