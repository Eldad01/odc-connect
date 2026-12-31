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

    /**
     * Enregistre la dernière position, arrondie au niveau choisi : la position
     * exacte n'est jamais gardée (ni la précision en mètres envoyée par
     * l'appareil). Renvoie vrai si le point arrondi a changé.
     */
    public boolean placer(double latitudeExacte, double longitudeExacte, NiveauPosition niveau,
            LocalDateTime maintenant) {
        double nouvelleLatitude = niveau.arrondir(latitudeExacte);
        double nouvelleLongitude = niveau.arrondir(longitudeExacte);
        boolean change = latitude == null || latitude != nouvelleLatitude || longitude != nouvelleLongitude;
        this.latitude = nouvelleLatitude;
        this.longitude = nouvelleLongitude;
        this.precisionMetres = null;
        this.datePosition = maintenant;
        return change;
    }

    /**
     * Passage à un autre niveau : vers un niveau moins précis, le point est
     * ré-arrondi ; vers un niveau plus précis, il est effacé (sa précision est
     * déjà perdue) jusqu'au prochain envoi. Renvoie vrai si le point a changé.
     */
    public boolean changerDeNiveau(NiveauPosition ancien, NiveauPosition nouveau) {
        if (latitude == null || ancien == nouveau) {
            return false;
        }
        if (nouveau.plusPrecisQue(ancien)) {
            effacerPoint();
            return true;
        }
        double nouvelleLatitude = nouveau.arrondir(latitude);
        double nouvelleLongitude = nouveau.arrondir(longitude);
        boolean change = latitude != nouvelleLatitude || longitude != nouvelleLongitude;
        this.latitude = nouvelleLatitude;
        this.longitude = nouvelleLongitude;
        return change;
    }

    /** Efface le point (le partage reste actif) ; contrainte ck_position_complete de V5. */
    public void effacerPoint() {
        this.latitude = null;
        this.longitude = null;
        this.precisionMetres = null;
        this.datePosition = null;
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
