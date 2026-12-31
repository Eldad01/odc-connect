package com.odc.backend.entite;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

/** Administrateur ou participant (table utilisateur). */
@Entity
@Table(name = "utilisateur")
public class Utilisateur {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "nom", nullable = false, length = 100)
    private String nom;

    @Column(name = "prenom", nullable = false, length = 100)
    private String prenom;

    @Column(name = "email", nullable = false, unique = true, length = 255)
    private String email;

    /** Haché avec BCrypt ; vide tant que le compte n'est pas activé. */
    @Column(name = "mot_de_passe", length = 100)
    private String motDePasse;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    private Role role;

    @Enumerated(EnumType.STRING)
    @Column(name = "statut", nullable = false, length = 30)
    private StatutCompte statut;

    /**
     * Échecs de connexion consécutifs ; remis à 0 après une connexion réussie
     * (section 4.2).
     */
    @Column(name = "nombre_echecs", nullable = false)
    private int nombreEchecs;

    /**
     * Heure du premier échec de la série en cours (V3) : les échecs ne comptent
     * que dans les 15 minutes qui suivent. Vide s'il n'y a aucun échec à compter.
     */
    @Column(name = "date_premier_echec")
    private LocalDateTime datePremierEchec;

    /** Fin du blocage après 5 échecs ; vide si le compte n'est pas bloqué. */
    @Column(name = "bloque_jusqua")
    private LocalDateTime bloqueJusqua;

    @Column(name = "date_creation", nullable = false, updatable = false)
    private LocalDateTime dateCreation;

    /**
     * Dernière requête authentifiée (V5), mise à jour au plus une fois par
     * minute : sert au statut « en ligne ».
     */
    @Column(name = "derniere_activite")
    private LocalDateTime derniereActivite;

    /** Confirmations de lecture des messages (V5), activées par défaut. */
    @Column(name = "confirmation_lecture", nullable = false)
    private boolean confirmationLecture = true;

    /** Profil (V8), facultatif : présentation libre, 500 caractères au plus. */
    @Column(name = "bio", length = 500)
    private String bio;

    @Column(name = "ville", length = 100)
    private String ville;

    @Column(name = "pays", length = 100)
    private String pays;

    /**
     * Téléphone (V8), unique quand il est renseigné. Jamais renvoyé à un autre
     * participant ni écrit dans les journaux : seul l'administrateur le voit en clair.
     */
    @Column(name = "telephone", length = 16)
    private String telephone;

    /** Date d'acceptation de la charte de la communauté (inscription par lien, V14). */
    @Column(name = "date_acceptation_charte")
    private LocalDateTime dateAcceptationCharte;

    /** Lien d'invitation qui a servi à créer le compte (V14) ; vide pour une invitation par e-mail. */
    @Column(name = "lien_invitation_id")
    private Long lienInvitationId;

    /** Niveau de précision de la position partagée (V20), VILLE par défaut ; gardé partage désactivé. */
    @Enumerated(EnumType.STRING)
    @Column(name = "niveau_position", nullable = false, length = 10)
    private NiveauPosition niveauPosition = NiveauPosition.VILLE;

    protected Utilisateur() {
        // constructeur exigé par JPA
    }

    public Utilisateur(String nom, String prenom, String email, Role role, StatutCompte statut) {
        this.nom = nom;
        this.prenom = prenom;
        this.email = email;
        this.role = role;
        this.statut = statut;
    }

    @PrePersist
    void avantCreation() {
        if (dateCreation == null) {
            dateCreation = LocalDateTime.now();
        }
    }

    public Long getId() {
        return id;
    }

    public LocalDateTime getDateCreation() {
        return dateCreation;
    }

    public String getNom() {
        return nom;
    }

    public void setNom(String nom) {
        this.nom = nom;
    }

    public String getPrenom() {
        return prenom;
    }

    public void setPrenom(String prenom) {
        this.prenom = prenom;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getMotDePasse() {
        return motDePasse;
    }

    public void setMotDePasse(String motDePasse) {
        this.motDePasse = motDePasse;
    }

    public Role getRole() {
        return role;
    }

    public void setRole(Role role) {
        this.role = role;
    }

    public StatutCompte getStatut() {
        return statut;
    }

    public void setStatut(StatutCompte statut) {
        this.statut = statut;
    }

    public int getNombreEchecs() {
        return nombreEchecs;
    }

    public void setNombreEchecs(int nombreEchecs) {
        this.nombreEchecs = nombreEchecs;
    }

    public LocalDateTime getDatePremierEchec() {
        return datePremierEchec;
    }

    public void setDatePremierEchec(LocalDateTime datePremierEchec) {
        this.datePremierEchec = datePremierEchec;
    }

    public LocalDateTime getBloqueJusqua() {
        return bloqueJusqua;
    }

    public void setBloqueJusqua(LocalDateTime bloqueJusqua) {
        this.bloqueJusqua = bloqueJusqua;
    }

    public LocalDateTime getDerniereActivite() {
        return derniereActivite;
    }

    public void setDerniereActivite(LocalDateTime derniereActivite) {
        this.derniereActivite = derniereActivite;
    }

    public boolean isConfirmationLecture() {
        return confirmationLecture;
    }

    public void setConfirmationLecture(boolean confirmationLecture) {
        this.confirmationLecture = confirmationLecture;
    }

    public String getBio() {
        return bio;
    }

    public void setBio(String bio) {
        this.bio = bio;
    }

    public String getVille() {
        return ville;
    }

    public void setVille(String ville) {
        this.ville = ville;
    }

    public String getPays() {
        return pays;
    }

    public void setPays(String pays) {
        this.pays = pays;
    }

    public String getTelephone() {
        return telephone;
    }

    public void setTelephone(String telephone) {
        this.telephone = telephone;
    }

    public LocalDateTime getDateAcceptationCharte() {
        return dateAcceptationCharte;
    }

    public void setDateAcceptationCharte(LocalDateTime dateAcceptationCharte) {
        this.dateAcceptationCharte = dateAcceptationCharte;
    }

    public Long getLienInvitationId() {
        return lienInvitationId;
    }

    public void setLienInvitationId(Long lienInvitationId) {
        this.lienInvitationId = lienInvitationId;
    }

    public NiveauPosition getNiveauPosition() {
        return niveauPosition;
    }

    public void setNiveauPosition(NiveauPosition niveauPosition) {
        this.niveauPosition = niveauPosition;
    }
}
