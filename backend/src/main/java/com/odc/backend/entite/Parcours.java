package com.odc.backend.entite;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * Formation suivie par un participant (US 10, RG 02) : un seul parcours par
 * formation, qui regroupe une ou plusieurs périodes (sessions).
 */
@Entity
@Table(name = "parcours", uniqueConstraints = @UniqueConstraint(name = "uk_parcours", columnNames = { "participant_id",
        "formation_id" }))
public class Parcours {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "participant_id", nullable = false)
    private Utilisateur participant;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "formation_id", nullable = false)
    private Formation formation;

    /**
     * Sessions suivies dans cette formation, la plus ancienne déclaration d'abord.
     */
    @OneToMany(mappedBy = "parcours", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("dateDeclaration ASC")
    private List<PeriodeParcours> periodes = new ArrayList<>();

    protected Parcours() {
        // constructeur exigé par JPA
    }

    public Parcours(Utilisateur participant, Formation formation) {
        this.participant = participant;
        this.formation = formation;
    }

    /** Crée une nouvelle période (EN_ATTENTE) et la rattache à ce parcours. */
    public PeriodeParcours ajouterPeriode(StatutParcours statut, LocalDate dateDebut, LocalDate dateFin,
            boolean certificatObtenu) {
        PeriodeParcours periode = new PeriodeParcours(this, statut, dateDebut, dateFin, certificatObtenu);
        periodes.add(periode);
        return periode;
    }

    /** Retire une période ; elle est supprimée de la base (orphanRemoval). */
    public void retirerPeriode(PeriodeParcours periode) {
        periodes.remove(periode);
    }

    /**
     * Une formation compte dès qu'au moins une de ses périodes est validée (RG 14).
     */
    public boolean estValide() {
        return periodes.stream().anyMatch(p -> p.getVerification() == StatutVerification.VALIDE);
    }

    public Long getId() {
        return id;
    }

    public Utilisateur getParticipant() {
        return participant;
    }

    public Formation getFormation() {
        return formation;
    }

    /**
     * Liste en lecture seule : on passe par ajouterPeriode et retirerPeriode pour
     * la modifier.
     */
    public List<PeriodeParcours> getPeriodes() {
        return Collections.unmodifiableList(periodes);
    }
}