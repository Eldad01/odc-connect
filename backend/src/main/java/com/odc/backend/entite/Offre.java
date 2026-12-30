package com.odc.backend.entite;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.hibernate.annotations.BatchSize;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

/** Opportunité professionnelle publiée par un administrateur (table offre). */
@Entity
@Table(name = "offre")
public class Offre {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "titre", nullable = false, length = 200)
    private String titre;

    @Column(name = "organisation", nullable = false, length = 200)
    private String organisation;

    @Enumerated(EnumType.STRING)
    @Column(name = "type_contrat", nullable = false, length = 30)
    private TypeOffre typeContrat;

    @Column(name = "description", nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(name = "competences_requises", nullable = false, columnDefinition = "TEXT")
    private String competencesRequises;

    /**
     * Ancien contact de candidature (avant V9), gardé en lecture seulement :
     * l'API n'écrit plus dedans. Le contact passe par lienSite et emailContact.
     */
    @Column(name = "contact_candidature", length = 255, insertable = false, updatable = false)
    private String contactCandidature;

    /** Lieu de l'offre (V9), par exemple « Dakar » ou « En ligne ». */
    @Column(name = "lieu", length = 100)
    private String lieu;

    /** Durée en texte court (V9), par exemple « 6 mois ». */
    @Column(name = "duree", length = 50)
    private String duree;

    @Enumerated(EnumType.STRING)
    @Column(name = "contrat", length = 3)
    private ContratOffre contrat;

    /** Missions de l'offre, dans l'ordre (table offre_mission, V9). */
    @ElementCollection
    @CollectionTable(name = "offre_mission", joinColumns = @JoinColumn(name = "offre_id"))
    @OrderColumn(name = "ordre")
    @Column(name = "texte", nullable = false, length = 300)
    @BatchSize(size = 100)
    private List<String> missions = new ArrayList<>();

    /** Lien du site de candidature (https). */
    @Column(name = "lien_site", length = 500)
    private String lienSite;

    @Column(name = "email_contact", length = 255)
    private String emailContact;

    /** Date de clôture : manuelle, ou date limite à l'expiration (V9). */
    @Column(name = "date_cloture")
    private LocalDateTime dateCloture;

    /** PDF de l'offre (V9) : les trois champs sont remplis ensemble, ou vides. */
    @Column(name = "pdf_nom_origine", length = 255)
    private String pdfNomOrigine;

    @Column(name = "pdf_taille")
    private Long pdfTaille;

    @Column(name = "pdf_emplacement", length = 255)
    private String pdfEmplacement;

    @Column(name = "date_publication", nullable = false, updatable = false)
    private LocalDateTime datePublication;

    /** Facultative en attendant la décision sur I 1. */
    @Column(name = "date_limite")
    private LocalDateTime dateLimite;

    @Enumerated(EnumType.STRING)
    @Column(name = "statut", nullable = false, length = 20)
    private StatutOffre statut = StatutOffre.ACTIVE;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "auteur_id", nullable = false)
    private Utilisateur auteur;

    @Column(name = "nombre_consultations", nullable = false)
    private int nombreConsultations = 0;

    /** Formations ciblées par l'offre (RG 05), via la table offre_formation. */
    @ManyToMany
    @JoinTable(name = "offre_formation",
            joinColumns = @JoinColumn(name = "offre_id"),
            inverseJoinColumns = @JoinColumn(name = "formation_id"))
    private Set<Formation> formations = new HashSet<>();

    protected Offre() {
        // constructeur exigé par JPA
    }

    /**
     * Le contact donné (ancienne forme) est rangé dans emailContact s'il contient
     * « @ », sinon dans lienSite ; il peut être vide.
     */
    public Offre(String titre, String organisation, TypeOffre typeContrat, String description,
                 String competencesRequises, String contact, Utilisateur auteur) {
        this.titre = titre;
        this.organisation = organisation;
        this.typeContrat = typeContrat;
        this.description = description;
        this.competencesRequises = competencesRequises;
        this.auteur = auteur;
        rangerContact(contact);
    }

    public Offre(String titre, String organisation, String typeContrat, String description,
                 String competencesRequises, String contactCandidature, Utilisateur auteur) {
        this(titre, organisation, TypeOffre.valueOf(typeContrat), description,
                competencesRequises, contactCandidature, auteur);
    }

    @PrePersist
    void avantCreation() {
        if (datePublication == null) {
            datePublication = LocalDateTime.now();
        }
    }

    public Long getId() {
        return id;
    }

    public LocalDateTime getDatePublication() {
        return datePublication;
    }

    public String getTitre() {
        return titre;
    }

    public void setTitre(String titre) {
        this.titre = titre;
    }

    public String getOrganisation() {
        return organisation;
    }

    public void setOrganisation(String organisation) {
        this.organisation = organisation;
    }

    public TypeOffre getTypeContrat() {
        return typeContrat;
    }

    public void setTypeContrat(TypeOffre typeContrat) {
        this.typeContrat = typeContrat;
    }

    public void setTypeContrat(String typeContrat) {
        this.typeContrat = TypeOffre.valueOf(typeContrat);
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getCompetencesRequises() {
        return competencesRequises;
    }

    public void setCompetencesRequises(String competencesRequises) {
        this.competencesRequises = competencesRequises;
    }

    /** Valeur brute de l'ancienne colonne (offres d'avant V9). */
    public String getContactCandidature() {
        return contactCandidature;
    }

    /**
     * Contact affiché sous l'ancien nom contactCandidature : l'e-mail s'il
     * existe, sinon le lien, sinon l'ancienne valeur.
     */
    public String contactAffiche() {
        if (emailContact != null) {
            return emailContact;
        }
        return lienSite != null ? lienSite : contactCandidature;
    }

    /** Range un contact de l'ancienne forme : e-mail s'il contient « @ », sinon lien. */
    public void rangerContact(String contact) {
        if (contact == null || contact.isBlank()) {
            return;
        }
        if (contact.contains("@")) {
            this.emailContact = contact.trim();
        } else {
            this.lienSite = contact.trim();
        }
    }

    /** Vrai si l'offre a au moins un moyen de candidater : PDF, lien ou e-mail. */
    public boolean aUnMoyenDeCandidature() {
        return aUnPdf() || lienSite != null || emailContact != null;
    }

    public boolean aUnPdf() {
        return pdfEmplacement != null;
    }

    /** Clôture manuelle : statut CLOTUREE et date de clôture. */
    public void cloturer(LocalDateTime maintenant) {
        this.statut = StatutOffre.CLOTUREE;
        this.dateCloture = maintenant;
    }

    /** Attache un PDF (remplace l'ancien ; son fichier est effacé par le service). */
    public void attacherPdf(String nomOrigine, long taille, String emplacement) {
        this.pdfNomOrigine = nomOrigine;
        this.pdfTaille = taille;
        this.pdfEmplacement = emplacement;
    }

    public void retirerPdf() {
        this.pdfNomOrigine = null;
        this.pdfTaille = null;
        this.pdfEmplacement = null;
    }

    public String getLieu() {
        return lieu;
    }

    public void setLieu(String lieu) {
        this.lieu = lieu;
    }

    public String getDuree() {
        return duree;
    }

    public void setDuree(String duree) {
        this.duree = duree;
    }

    public ContratOffre getContrat() {
        return contrat;
    }

    public void setContrat(ContratOffre contrat) {
        this.contrat = contrat;
    }

    public List<String> getMissions() {
        return missions;
    }

    public void setMissions(List<String> missions) {
        this.missions.clear();
        this.missions.addAll(missions);
    }

    public String getLienSite() {
        return lienSite;
    }

    public void setLienSite(String lienSite) {
        this.lienSite = lienSite;
    }

    public String getEmailContact() {
        return emailContact;
    }

    public void setEmailContact(String emailContact) {
        this.emailContact = emailContact;
    }

    public LocalDateTime getDateCloture() {
        return dateCloture;
    }

    public String getPdfNomOrigine() {
        return pdfNomOrigine;
    }

    public Long getPdfTaille() {
        return pdfTaille;
    }

    public String getPdfEmplacement() {
        return pdfEmplacement;
    }

    public LocalDateTime getDateLimite() {
        return dateLimite;
    }

    public void setDateLimite(LocalDateTime dateLimite) {
        this.dateLimite = dateLimite;
    }

    public StatutOffre getStatut() {
        return statut;
    }

    public void setStatut(StatutOffre statut) {
        this.statut = statut;
    }

    public Utilisateur getAuteur() {
        return auteur;
    }

    public void setAuteur(Utilisateur auteur) {
        this.auteur = auteur;
    }

    public int getNombreConsultations() {
        return nombreConsultations;
    }

    public void setNombreConsultations(int nombreConsultations) {
        this.nombreConsultations = nombreConsultations;
    }

    public Set<Formation> getFormations() {
        return formations;
    }

    public void setFormations(Set<Formation> formations) {
        this.formations = formations;
    }
}
