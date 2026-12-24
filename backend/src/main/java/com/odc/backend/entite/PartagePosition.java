package com.odc.backend.entite;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.Set;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

/**
 * Partage de position actif d'un utilisateur (V5). Aucune ligne = mode
 * fantôme ; seule la dernière position est gardée (aucun historique). Les
 * destinataires choisis sont dans partage_position_destinataire.
 */
@Entity
@Table(name = "partage_position")
public class PartagePosition {

    @Id
    @Column(name = "utilisateur_id")
    private Long utilisateurId;

    @Enumerated(EnumType.STRING)
    @Column(name = "visibilite", nullable = false, length = 10)
    private VisibilitePosition visibilite;

    @Column(name = "latitude")
    private Double latitude;

    @Column(name = "longitude")
    private Double longitude;

    @Column(name = "precision_metres")
    private Integer precisionMetres;

    @Column(name = "date_position")
    private LocalDateTime datePosition;

    @Column(name = "date_debut", nullable = false)
    private LocalDateTime dateDebut;

    @Column(name = "date_fin")
    private LocalDateTime dateFin;

    @ElementCollection
    @CollectionTable(name = "partage_position_destinataire", joinColumns = @JoinColumn(name = "utilisateur_id"))
    @Column(name = "destinataire_id")
    private Set<Long> destinataires = new LinkedHashSet<>();

    protected PartagePosition() {
        // constructeur exigé par JPA
    }

    public PartagePosition(Long utilisateurId, LocalDateTime maintenant) {
        this.utilisateurId = utilisateurId;
        this.dateDebut = maintenant;
    }

    /** Change qui voit la position et jusqu'à quand (date de fin vide = sans limite). */
    public void regler(VisibilitePosition visibilite, Set<Long> destinataires, LocalDateTime dateFin) {
        this.visibilite = visibilite;
        this.destinataires.clear();
        this.destinataires.addAll(destinataires);
        this.dateFin = dateFin;
    }

    public void placer(double latitude, double longitude, Integer precisionMetres, LocalDateTime maintenant) {
        this.latitude = latitude;
        this.longitude = longitude;
        this.precisionMetres = precisionMetres;
        this.datePosition = maintenant;
    }

    public boolean estExpire(LocalDateTime maintenant) {
        return dateFin != null && !dateFin.isAfter(maintenant);
    }

    public Long getUtilisateurId() {
        return utilisateurId;
    }

    public VisibilitePosition getVisibilite() {
        return visibilite;
    }

    public Double getLatitude() {
        return latitude;
    }

    public Double getLongitude() {
        return longitude;
    }

    public Integer getPrecisionMetres() {
        return precisionMetres;
    }

    public LocalDateTime getDatePosition() {
        return datePosition;
    }

    public LocalDateTime getDateDebut() {
        return dateDebut;
    }

    public LocalDateTime getDateFin() {
        return dateFin;
    }

    public Set<Long> getDestinataires() {
        return destinataires;
    }
}
